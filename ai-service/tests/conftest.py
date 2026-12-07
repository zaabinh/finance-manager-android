import json

import pytest
from fastapi.testclient import TestClient

from app.config import Settings
from app.main import create_app

TOKEN = "t" * 32
H = {"X-Internal-Token": TOKEN}
CTX = {
    "referenceTime": "2026-12-03T10:00:00+07:00", "timeZone": "Asia/Ho_Chi_Minh", "locale": "vi-VN",
    "wallets": [{"name": "Tiền mặt", "type": "CASH"}], "categories": [{"name": "Ăn uống", "type": "EXPENSE"}],
}


def make_settings(**kw) -> Settings:
    return Settings(_env_file=None, ai_internal_token=kw.pop("token", TOKEN), **kw)


@pytest.fixture
def client():
    return TestClient(create_app(make_settings()))


def receipt_files(size=10, ctx=CTX):
    return {"image": ("r.jpg", b"\xff\xd8" + b"0" * size, "image/jpeg"), "context": (None, json.dumps(ctx))}


@pytest.fixture
def anyio_backend():
    return "asyncio"
