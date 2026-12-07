import re
from datetime import datetime
from typing import Annotated, Any, Literal

from pydantic import AwareDatetime, BaseModel, ConfigDict, Field, field_validator, model_validator

Amount = Annotated[int, Field(ge=1, le=999_999_999_999)]
FieldName = Literal[
    "type", "amountMinor", "currency", "note", "payee",
    "occurredAt", "walletId", "destinationWalletId", "categoryId",
]
TxType = Literal["EXPENSE", "INCOME", "TRANSFER"]
DATE_RE = re.compile(r"^\d{4}-\d{2}-\d{2}$")


class Strict(BaseModel):
    model_config = ConfigDict(extra="forbid")


def _check_date(v: str | None) -> str | None:
    if v is not None:
        if not DATE_RE.match(v):
            raise ValueError("must be YYYY-MM-DD")
        datetime.strptime(v, "%Y-%m-%d")
    return v


class NamedItem(Strict):
    name: str
    type: str


class Context(Strict):
    referenceTime: AwareDatetime
    timeZone: str
    locale: Literal["vi-VN"]
    wallets: list[NamedItem]
    categories: list[NamedItem]


class Hints(Strict):
    wallet: str | None = None
    destinationWallet: str | None = None
    category: str | None = None
    date: str | None = None

    _d = field_validator("date")(_check_date)


class RawDraft(Strict):
    type: TxType | None
    amountMinor: Amount | None
    currency: Literal["VND"] | None
    note: Annotated[str, Field(max_length=2000)] | None
    payee: Annotated[str, Field(max_length=160)] | None
    occurredAt: None = None
    walletId: None = None
    destinationWalletId: None = None
    categoryId: None = None
    hints: Hints
    missingFields: list[FieldName]
    uncertainFields: list[FieldName]
    source: Literal["VOICE", "RECEIPT", "CHAT"]

    @model_validator(mode="after")
    def _unique(self):
        for f in (self.missingFields, self.uncertainFields):
            if len(set(f)) != len(f):
                raise ValueError("duplicate field names")
        return self


class VoiceRequest(Strict):
    transcript: Annotated[str, Field(min_length=1, max_length=500)]
    alternatives: list[Annotated[str, Field(max_length=500)]] = Field(max_length=3)
    context: Context

    @field_validator("transcript")
    @classmethod
    def _strip(cls, v: str) -> str:
        v = v.strip()
        if not v:
            raise ValueError("blank")
        return v


class ReceiptExtraction(Strict):
    documentType: Literal["RECEIPT", "INVOICE", "TRANSFER_SLIP", "OTHER", "UNREADABLE"]
    paymentStatus: Literal["PAID", "UNPAID", "UNKNOWN"]
    merchant: str | None
    subtotalMinor: Amount | None
    discountMinor: Annotated[int, Field(ge=0, le=999_999_999_999)] | None
    taxMinor: Annotated[int, Field(ge=0, le=999_999_999_999)] | None
    totalMinor: Amount | None
    paidMinor: Amount | None
    currency: Literal["VND"] | None
    transactionDate: str | None
    paymentMethod: Literal["CASH", "CARD", "TRANSFER", "EWALLET", "UNKNOWN"]
    evidence: dict[str, Annotated[str, Field(max_length=120)]] | None = None

    _d = field_validator("transactionDate")(_check_date)


class DraftResult(Strict):  # what the model must produce for voice
    draft: RawDraft | None
    warnings: list[str]


class ReceiptResult(Strict):  # what the model must produce for receipt
    receipt: ReceiptExtraction
    draft: RawDraft | None
    warnings: list[str]


class VoiceResponse(DraftResult):
    model: str
    promptVersion: str


class ReceiptResponse(ReceiptResult):
    model: str
    promptVersion: str


class ToolResult(Strict):
    name: str
    args: dict[str, Any]
    result: dict[str, Any]


class ChatRequest(Strict):
    message: Annotated[str, Field(min_length=1, max_length=1000)]
    pendingDraft: RawDraft | None
    context: Context
    toolResults: list[ToolResult]


TOOL_ALLOWLIST = {"get_balance", "get_monthly_summary", "get_budget_status", "propose_transaction"}
MONTH_RE = re.compile(r"^\d{4}-(0[1-9]|1[0-2])$")


def _has_user_id(o: Any) -> bool:
    if isinstance(o, dict):
        return any(k.lower() == "userid" or _has_user_id(v) for k, v in o.items())
    if isinstance(o, list):
        return any(_has_user_id(v) for v in o)
    return False


class ToolCall(Strict):
    name: str
    args: dict[str, Any]

    @model_validator(mode="after")
    def _check(self):
        if self.name not in TOOL_ALLOWLIST:
            raise ValueError(f"tool not allowed: {self.name}")
        if _has_user_id(self.args):
            raise ValueError("userId is not allowed in tool args")
        a = self.args
        if self.name == "get_balance":
            if set(a) - {"walletName"} or not isinstance(a.get("walletName", ""), str):
                raise ValueError("bad get_balance args")
        elif self.name in ("get_monthly_summary", "get_budget_status"):
            if set(a) != {"month"} or not isinstance(a["month"], str) or not MONTH_RE.match(a["month"]):
                raise ValueError(f"bad {self.name} args")
        else:
            RawDraft.model_validate(a)
        return self


class ChatResponse(Strict):
    kind: Literal["tool_calls", "answer", "draft"]
    toolCalls: list[ToolCall] | None = None
    answer: str | None = None
    draft: RawDraft | None = None
    model: str
    promptVersion: str
