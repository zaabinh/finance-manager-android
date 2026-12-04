import asyncio
import base64
import json

import httpx

from ..config import Settings
from ..errors import AIError, ModelOutputError


class OpenAICompatProvider:
    # Gemini returns transient 503 "overloaded" / 429 under load: retry fast failures only (never timeouts),
    # so the total stays inside Core's read timeout (20s voice/chat, 40s receipt).
    retry_delays = (1.0, 3.0)

    def __init__(self, settings: Settings, transport: httpx.AsyncBaseTransport | None = None):
        self.s = settings
        self.transport = transport

    async def _post(self, body: dict) -> tuple[dict, dict]:
        s = self.s
        if not (s.llm_base_url and s.llm_model and s.llm_api_key.get_secret_value()):
            raise AIError(503, "PROVIDER_UNAVAILABLE", "LLM provider is not configured")
        url = s.llm_base_url.rstrip("/") + "/chat/completions"
        headers = {"Authorization": f"Bearer {s.llm_api_key.get_secret_value()}"}
        for delay in (*self.retry_delays, None):
            try:
                async with httpx.AsyncClient(timeout=s.llm_timeout_seconds, transport=self.transport) as c:
                    r = await c.post(url, json={"model": s.llm_model, **body}, headers=headers)
            except httpx.TimeoutException:
                raise AIError(504, "TIMEOUT", "LLM provider timed out") from None
            except httpx.HTTPError:
                raise AIError(503, "PROVIDER_UNAVAILABLE", "LLM provider unreachable") from None
            if r.status_code not in (429, 503) or delay is None:
                break
            await asyncio.sleep(delay)
        if r.status_code == 429 or r.status_code >= 500:
            raise AIError(503, "PROVIDER_UNAVAILABLE", f"LLM provider returned {r.status_code}")
        if r.status_code >= 400:  # 4xx other than 429: our request/config is wrong
            raise AIError(503, "PROVIDER_UNAVAILABLE", f"LLM provider rejected request ({r.status_code})")
        try:
            data = r.json()
            return data["choices"][0]["message"], data.get("usage") or {}
        except (ValueError, KeyError, IndexError, TypeError):
            raise ModelOutputError("malformed provider response") from None

    async def generate_json(self, system, user, json_schema, images=None):
        content: list | str = user
        if images:
            content = [{"type": "text", "text": user}] + [
                {"type": "image_url",
                 "image_url": {"url": f"data:{ct};base64,{base64.b64encode(b).decode()}"}}
                for b, ct in images
            ]
        msg, usage = await self._post({
            "messages": [{"role": "system", "content": system}, {"role": "user", "content": content}],
            "response_format": {"type": "json_schema", "json_schema": {
                "name": json_schema["name"], "schema": json_schema["schema"], "strict": True}},
        })
        try:
            out = json.loads(msg.get("content") or "")
        except ValueError:
            raise ModelOutputError("model output is not JSON") from None
        if not isinstance(out, dict):
            raise ModelOutputError("model output is not a JSON object")
        return out, usage

    async def chat_with_tools(self, system, user, tools):
        msg, usage = await self._post({
            "messages": [{"role": "system", "content": system}, {"role": "user", "content": user}],
            "tools": tools,
        })
        if msg.get("tool_calls"):
            try:
                calls = [{"name": t["function"]["name"], "args": json.loads(t["function"]["arguments"] or "{}")}
                         for t in msg["tool_calls"]]
            except (ValueError, KeyError, TypeError):
                raise ModelOutputError("bad tool call") from None
            return {"tool_calls": calls}, usage
        return {"content": msg.get("content") or ""}, usage
