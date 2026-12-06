"""Deterministic offline provider. Not a parser: fixed canned output keyed by schema name."""
import json

_HINTS = {"wallet": "Tiền mặt", "destinationWallet": None, "category": None, "date": None}


def _draft(source: str) -> dict:
    return {
        "type": "EXPENSE", "amountMinor": 45000, "currency": "VND", "note": None, "payee": None,
        "occurredAt": None, "walletId": None, "destinationWalletId": None, "categoryId": None,
        "hints": dict(_HINTS), "missingFields": [], "uncertainFields": ["categoryId"], "source": source,
    }


class MockProvider:
    async def generate_json(self, system, user, json_schema, images=None):
        usage = {"mock": True}
        if json_schema["name"] == "voice":
            if "thời tiết" in user:
                return {"draft": None, "warnings": ["NOT_A_TRANSACTION"]}, usage
            return {"draft": _draft("VOICE"), "warnings": []}, usage
        receipt = {
            "documentType": "RECEIPT", "paymentStatus": "PAID", "merchant": "Mock Mart",
            "subtotalMinor": None, "discountMinor": None, "taxMinor": None, "totalMinor": 45000,
            "paidMinor": 45000, "currency": "VND", "transactionDate": None, "paymentMethod": "CASH",
        }
        return {"receipt": receipt, "draft": _draft("RECEIPT"), "warnings": []}, usage

    async def chat_with_tools(self, system, user, tools):
        data = json.loads(user)
        if data["toolResults"]:
            return {"content": "Mock: đã có số liệu."}, {"mock": True}
        if "tháng" in data["message"].lower():
            return {"tool_calls": [{"name": "get_monthly_summary", "args": {"month": "2026-12"}}]}, {"mock": True}
        if "ghi" in data["message"]:
            return {"tool_calls": [{"name": "propose_transaction", "args": _draft("CHAT")}]}, {"mock": True}
        return {"content": "Mock: xin chào."}, {"mock": True}
