from .schemas import Hints, RawDraft, ReceiptResult

TOLERANCE = 1000  # đ; rounding slack between printed lines and total


# Warnings fully determined by the fields; model-emitted copies are dropped and re-derived.
DERIVED = {"NOT_A_RECEIPT", "UNREADABLE", "UNPAID_DOCUMENT", "UNSUPPORTED_CURRENCY", "AMOUNT_INCONSISTENT"}


def _warnings(r, extra: list[str]) -> list[str]:
    out = [w for w in extra if w not in DERIVED]
    if r.documentType == "OTHER":
        out.append("NOT_A_RECEIPT")
    elif r.documentType == "UNREADABLE":
        out.append("UNREADABLE")
    if r.paymentStatus == "UNPAID":
        out.append("UNPAID_DOCUMENT")
    if r.currency not in (None, "VND"):
        out.append("UNSUPPORTED_CURRENCY")
    if r.subtotalMinor is not None and r.totalMinor is not None:
        base = r.subtotalMinor - (r.discountMinor or 0)
        excl, incl = base + (r.taxMinor or 0), base
        if abs(excl - r.totalMinor) > TOLERANCE and abs(incl - r.totalMinor) > TOLERANCE:
            out.append("AMOUNT_INCONSISTENT")
    return list(dict.fromkeys(out))  # dedupe, stable


def apply_rules(result: ReceiptResult) -> ReceiptResult:
    r = result.receipt
    warnings = _warnings(r, result.warnings)
    keep = (
        r.documentType in ("RECEIPT", "TRANSFER_SLIP")
        and r.paymentStatus != "UNPAID"
        and r.totalMinor is not None and r.totalMinor > 0
        and "UNSUPPORTED_CURRENCY" not in warnings
    )
    draft = result.draft
    if not keep:
        draft = None
    else:
        if draft is None:
            draft = RawDraft(
                type="EXPENSE", amountMinor=r.totalMinor, currency="VND", note=None, payee=None,
                hints=Hints(), missingFields=["walletId", "categoryId"], uncertainFields=[], source="RECEIPT",
            )
        elif draft.amountMinor != r.totalMinor:
            draft.amountMinor = r.totalMinor
            if "amountMinor" not in draft.uncertainFields:
                draft.uncertainFields.append("amountMinor")
        draft.currency = "VND"
        draft.source = "RECEIPT"
        if draft.hints.date is None:
            draft.hints.date = r.transactionDate
    return ReceiptResult(receipt=r, draft=draft, warnings=warnings)
