import json
from pathlib import Path

import pytest

from app.receipt_rules import apply_rules
from app.schemas import RawDraft, ReceiptExtraction, ReceiptResult

BASE = dict(documentType="RECEIPT", paymentStatus="PAID", merchant=None, subtotalMinor=None, discountMinor=None,
            taxMinor=None, totalMinor=49000, paidMinor=50000, currency="VND", transactionDate="2026-12-04",
            paymentMethod="CASH")
DRAFT = dict(type="EXPENSE", amountMinor=49000, currency="VND", note=None, payee=None,
             hints={}, missingFields=[], uncertainFields=[], source="RECEIPT")


def run(draft=DRAFT, warnings=(), **kw):
    return apply_rules(ReceiptResult(
        receipt=ReceiptExtraction(**{**BASE, **kw}),
        draft=RawDraft(**draft) if draft else None, warnings=list(warnings)))


def test_draft_gating():
    assert run().draft is not None
    for kw in ({"documentType": "INVOICE"}, {"documentType": "OTHER"}, {"documentType": "UNREADABLE"},
               {"paymentStatus": "UNPAID"}, {"totalMinor": None}):
        assert run(**kw).draft is None
    assert run(paymentStatus="UNKNOWN").draft is not None
    assert run(currency=None).draft is not None


def test_warnings():
    assert run(documentType="OTHER").warnings == ["NOT_A_RECEIPT"]
    assert run(documentType="UNREADABLE").warnings == ["UNREADABLE"]
    assert run(paymentStatus="UNPAID").warnings == ["UNPAID_DOCUMENT"]
    assert run(documentType="INVOICE", paymentStatus="UNKNOWN").warnings == []
    assert run(warnings=["MULTIPLE_TOTALS", "MULTIPLE_TOTALS"]).warnings == ["MULTIPLE_TOTALS"]
    assert run(documentType="OTHER", warnings=["NOT_A_RECEIPT"]).warnings == ["NOT_A_RECEIPT"]


def test_model_derived_warnings_dropped():
    w = ["AMOUNT_INCONSISTENT", "UNPAID_DOCUMENT", "NOT_A_RECEIPT", "UNREADABLE", "UNSUPPORTED_CURRENCY", "MULTIPLE_TOTALS"]
    assert run(warnings=w).warnings == ["MULTIPLE_TOTALS"]


def test_amount_inconsistent():
    f = lambda **kw: "AMOUNT_INCONSISTENT" in run(**kw).warnings
    assert not f(subtotalMinor=238889, taxMinor=19111, totalMinor=258000)  # tax-exclusive
    assert not f(subtotalMinor=2098000, taxMinor=155406, totalMinor=2098000)  # tax-inclusive
    assert not f(subtotalMinor=20000, discountMinor=1000, totalMinor=19000)
    assert f(subtotalMinor=100000, taxMinor=8000, totalMinor=50000)
    r = run(subtotalMinor=100000, totalMinor=50000)
    assert r.receipt.totalMinor == 50000  # never auto-fixed


def test_draft_amount_is_total():
    d = run(draft={**DRAFT, "amountMinor": 50000}).draft
    assert d.amountMinor == 49000 and d.uncertainFields == ["amountMinor"]
    d = run(draft={**DRAFT, "amountMinor": 50000, "uncertainFields": ["amountMinor"]}).draft
    assert d.uncertainFields == ["amountMinor"]
    d = run().draft
    assert d.uncertainFields == [] and d.hints.date == "2026-12-04" and d.currency == "VND"
    assert d.walletId is None and d.categoryId is None


def test_missing_draft_is_built():
    d = run(draft=None).draft
    assert (d.type, d.amountMinor, d.source, d.hints.date) == ("EXPENSE", 49000, "RECEIPT", "2026-12-04")
    assert d.hints.wallet is None and d.hints.category is None
    assert d.missingFields == ["walletId", "categoryId"]


def test_non_vnd_unsupported():
    r = apply_rules(ReceiptResult.model_construct(
        receipt=ReceiptExtraction.model_construct(**{**BASE, "currency": "USD"}),
        draft=RawDraft(**DRAFT), warnings=[]))
    assert r.draft is None and r.warnings == ["UNSUPPORTED_CURRENCY"]


ROWS = [json.loads(l) for l in (Path(__file__).parent.parent / "eval/receipt/manifest.jsonl")
        .read_text(encoding="utf8").splitlines() if l.strip()]


@pytest.mark.parametrize("row", ROWS, ids=lambda r: r["id"])
@pytest.mark.parametrize("wrong", [False, True])
def test_manifest(row, wrong):
    exp = row["expected"]
    draft = exp["draft"]
    if wrong:
        draft = {**DRAFT, "amountMinor": 1}
    out = apply_rules(ReceiptResult.model_validate({"receipt": exp["receipt"], "draft": draft, "warnings": []}))
    assert out.warnings == exp["warnings"]
    assert (out.draft is not None) == (exp["draft"] is not None)
    if out.draft:
        assert out.draft.amountMinor == exp["receipt"]["totalMinor"]
        if not wrong:
            assert out.draft.model_dump() == exp["draft"]
