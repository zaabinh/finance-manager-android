import json

from ..normalize import parse_typed_amount
from ..schemas import TOOL_ALLOWLIST, ChatRequest, ChatResponse, RawDraft, ToolCall
from .common import flag_amount, load_prompt, run_validated

VERSION = "chat-v2"
_STR = {"type": "string"}
TOOLS = [
    {"type": "function", "function": {"name": "get_balance", "description": "Wallet balances",
     "parameters": {"type": "object", "properties": {"walletName": _STR}, "additionalProperties": False}}},
    {"type": "function", "function": {"name": "get_monthly_summary", "description": "Income/expense for a month",
     "parameters": {"type": "object", "properties": {"month": _STR}, "required": ["month"],
                    "additionalProperties": False}}},
    {"type": "function", "function": {"name": "get_budget_status", "description": "Budget status for a month",
     "parameters": {"type": "object", "properties": {"month": _STR}, "required": ["month"],
                    "additionalProperties": False}}},
    {"type": "function", "function": {"name": "propose_transaction", "description": "Propose a draft for user review",
     "parameters": RawDraft.model_json_schema()}},
]
assert {t["function"]["name"] for t in TOOLS} == TOOL_ALLOWLIST


def _parse(raw: dict) -> dict:
    if "tool_calls" in raw:
        calls = [ToolCall.model_validate(c) for c in raw["tool_calls"]]
        if not calls:
            raise ValueError("empty tool_calls")
        props = [c for c in calls if c.name == "propose_transaction"]
        if props:
            if len(calls) > 1:
                raise ValueError("propose_transaction must be the only call")
            d = RawDraft.model_validate(props[0].args)
            d.source = "CHAT"
            return {"kind": "draft", "draft": d}
        return {"kind": "tool_calls", "toolCalls": [c.model_dump() for c in calls]}
    text = (raw.get("content") or "").strip()
    if not text:
        raise ValueError("empty answer")
    return {"kind": "answer", "answer": text}


async def run(provider, model_id: str, req: ChatRequest) -> dict:
    user = json.dumps(req.model_dump(mode="json"), ensure_ascii=False)
    res = await run_validated(
        lambda u: provider.chat_with_tools(load_prompt(VERSION), u, TOOLS), _parse, user)
    typed = parse_typed_amount(req.message)
    if (d := res.get("draft")) and typed is not None and d.amountMinor != typed:
        if d.amountMinor == typed * 100:  # model treated VND as having cents
            d.amountMinor = typed
        else:
            flag_amount(d)  # e.g. "chia đôi 100k": keep the model's value, user reviews
    out = ChatResponse(**res, model=model_id, promptVersion=VERSION).model_dump()
    return {k: v for k, v in out.items() if v is not None}  # drop absent top-level branches only
