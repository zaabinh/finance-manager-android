import json

import httpx
import pytest

from app.errors import AIError
from app.pipelines import chat as chat_pipe, voice
from app.providers.openai_compat import OpenAICompatProvider
from app.schemas import ChatRequest, VoiceRequest
from tests.conftest import CTX, make_settings

S = make_settings(llm_provider="openai_compat", llm_api_key="k", llm_base_url="http://llm/v1", llm_model="m")
GOOD = {"draft": None, "warnings": ["NOT_A_TRANSACTION"]}
REQ = VoiceRequest(transcript="x", alternatives=[], context=CTX)


def completion(content=None, tool_calls=None):
    return httpx.Response(200, json={"choices": [{"message": {"content": content, "tool_calls": tool_calls}}],
                                     "usage": {"total_tokens": 1}})


@pytest.fixture(autouse=True)
def no_retry_wait(monkeypatch):
    monkeypatch.setattr(OpenAICompatProvider, "retry_delays", (0, 0))


def provider(handler):
    return OpenAICompatProvider(S, httpx.MockTransport(handler))


async def run_voice(handler):
    return await voice.run(provider(handler), "p/m", REQ)


@pytest.mark.anyio
async def test_structured_output_parse():
    seen = {}

    def h(req):
        seen.update(json.loads(req.content))
        assert req.url.path == "/v1/chat/completions" and req.headers["authorization"] == "Bearer k"
        return completion(json.dumps(GOOD))

    r = await run_voice(h)
    assert r.draft is None and r.warnings == ["NOT_A_TRANSACTION"]
    assert seen["response_format"]["type"] == "json_schema"


@pytest.mark.anyio
async def test_images_as_data_url():
    seen = {}

    def h(req):
        seen.update(json.loads(req.content))
        return completion("{}")

    await provider(h).generate_json("s", "u", {"name": "n", "schema": {}}, images=[(b"abc", "image/png")])
    assert seen["messages"][1]["content"][1]["image_url"]["url"] == "data:image/png;base64,YWJj"


@pytest.mark.anyio
async def test_invalid_then_retry_ok():
    calls = []

    def h(req):
        calls.append(json.loads(req.content)["messages"][1]["content"])
        return completion("not json" if len(calls) == 1 else json.dumps(GOOD))

    await run_voice(h)
    assert len(calls) == 2 and "Previous output was invalid" in calls[1]


@pytest.mark.anyio
async def test_invalid_twice_502():
    n = []

    def h(req):
        n.append(1)
        return completion(json.dumps({"draft": {"type": "BOGUS"}, "warnings": []}))

    with pytest.raises(AIError) as e:
        await run_voice(h)
    assert e.value.status == 502 and e.value.error == "BAD_OUTPUT" and len(n) == 2


@pytest.mark.parametrize("status", [429, 500, 503])
@pytest.mark.anyio
async def test_provider_down_503(status):
    with pytest.raises(AIError) as e:
        await run_voice(lambda req: httpx.Response(status))
    assert e.value.status == 503 and e.value.error == "PROVIDER_UNAVAILABLE"


@pytest.mark.anyio
async def test_timeout_504():
    def h(req):
        raise httpx.ReadTimeout("t")

    with pytest.raises(AIError) as e:
        await run_voice(h)
    assert e.value.status == 504 and e.value.error == "TIMEOUT"


@pytest.mark.anyio
async def test_network_503():
    def h(req):
        raise httpx.ConnectError("c")

    with pytest.raises(AIError) as e:
        await run_voice(h)
    assert e.value.status == 503


def tc(name, args):
    return [{"function": {"name": name, "arguments": json.dumps(args)}}]


CHAT = ChatRequest(message="m", pendingDraft=None, context=CTX, toolResults=[])


async def run_chat(content_tool_calls):
    return await chat_pipe.run(provider(lambda r: completion(tool_calls=content_tool_calls)), "p/m", CHAT)


@pytest.mark.anyio
async def test_chat_tool_call_ok():
    j = await run_chat(tc("get_budget_status", {"month": "2026-12"}))
    assert j["kind"] == "tool_calls" and j["toolCalls"][0]["name"] == "get_budget_status"


@pytest.mark.parametrize("calls", [
    tc("delete_everything", {}),
    tc("get_balance", {"userId": "u1"}),
    tc("get_balance", {"walletName": "x", "nested": {"UserId": 1}}),
    tc("get_monthly_summary", {"month": "12/2026"}),
])
@pytest.mark.anyio
async def test_chat_rejected_after_retry(calls):
    with pytest.raises(AIError) as e:
        await run_chat(calls)
    assert e.value.status == 502


@pytest.mark.anyio
async def test_transient_503_then_ok():
    n = []

    def handler(req):
        n.append(1)
        return httpx.Response(503) if len(n) < 3 else completion(json.dumps(GOOD))
    res = await run_voice(handler)
    assert res.warnings == ["NOT_A_TRANSACTION"] and len(n) == 3


@pytest.mark.parametrize("status,attempts", [(503, 3), (429, 3), (500, 1), (400, 1)])
@pytest.mark.anyio
async def test_retry_only_transient(status, attempts):
    n = []

    def handler(req):
        n.append(1)
        return httpx.Response(status)
    with pytest.raises(AIError):
        await run_voice(handler)
    assert len(n) == attempts
