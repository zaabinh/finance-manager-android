import json
from pathlib import Path

import pytest

from app.config import Settings
from app.main import create_app
from app.schemas import RawDraft
from tests.conftest import CTX, H, make_settings, receipt_files

VOICE = {"transcript": "hôm qua cà phê bốn lăm nghìn", "alternatives": [], "context": CTX}


def test_health_no_token(client):
    r = client.get("/health")
    assert r.status_code == 200 and r.json()["status"] == "UP" and r.json()["provider"] == "mock"


@pytest.mark.parametrize("headers", [{}, {"X-Internal-Token": "wrong"}])
def test_token_required(client, headers):
    r = client.post("/internal/v1/voice/extract", json=VOICE, headers=headers)
    assert r.status_code == 401 and r.json()["error"] == "UNAUTHORIZED"


def test_short_token_rejected_at_startup():
    with pytest.raises(RuntimeError):
        create_app(make_settings(token="short"))


def test_token_env_required(monkeypatch):
    monkeypatch.delenv("AI_INTERNAL_TOKEN", raising=False)
    with pytest.raises(Exception):
        Settings(_env_file=None)


def test_validation_422(client):
    r = client.post("/internal/v1/voice/extract", json={"transcript": "", "alternatives": [], "context": CTX}, headers=H)
    assert r.status_code == 422 and r.json()["error"] == "VALIDATION"
    r = client.post("/internal/v1/voice/extract", json={**VOICE, "extra": 1}, headers=H)
    assert r.status_code == 422


def test_voice_happy(client):
    j = client.post("/internal/v1/voice/extract", json=VOICE, headers=H).json()
    assert j["promptVersion"] == "voice-v1" and j["draft"]["source"] == "VOICE"
    assert j["draft"]["walletId"] is None and j["draft"]["occurredAt"] is None


def test_voice_not_a_transaction(client):
    j = client.post("/internal/v1/voice/extract", json={**VOICE, "transcript": "thời tiết hôm nay"}, headers=H).json()
    assert j["draft"] is None and j["warnings"] == ["NOT_A_TRANSACTION"]


def test_receipt_happy(client):
    r = client.post("/internal/v1/receipts/extract", files=receipt_files(), headers=H)
    j = r.json()
    assert r.status_code == 200 and j["receipt"]["totalMinor"] == 45000 and j["draft"]["source"] == "RECEIPT"


def test_receipt_too_large(client):
    r = client.post("/internal/v1/receipts/extract", files=receipt_files(7 * 1024 * 1024), headers=H)
    assert r.status_code == 413


def test_receipt_missing_image(client):
    r = client.post("/internal/v1/receipts/extract", files={"context": (None, json.dumps(CTX))}, headers=H)
    assert r.status_code == 422


def chat(client, message, results=()):
    body = {"message": message, "pendingDraft": None, "context": CTX, "toolResults": list(results)}
    return client.post("/internal/v1/chat/turn", json=body, headers=H).json()


def test_chat_kinds(client):
    j = chat(client, "Tháng này tôi chi bao nhiêu?")
    assert j["kind"] == "tool_calls" and j["toolCalls"][0] == {"name": "get_monthly_summary", "args": {"month": "2026-12"}}
    assert "draft" not in j
    r = [{"name": "get_monthly_summary", "args": {"month": "2026-12"}, "result": {"expense": 1}}]
    assert chat(client, "Tháng này tôi chi bao nhiêu?", r)["kind"] == "answer"
    j = chat(client, "ghi cà phê")
    assert j["kind"] == "draft" and j["draft"]["source"] == "CHAT"


def test_dataset_rows_validate():
    p = Path(__file__).resolve().parents[1] / "eval" / "voice" / "dev.jsonl"
    rows = [json.loads(line) for line in p.read_text(encoding="utf-8").splitlines() if line.strip()]
    checked = 0
    for row in rows[:3]:
        d = row["expected"]["draft"]
        if d is not None:
            RawDraft.model_validate(d)
            checked += 1
    assert checked >= 1
