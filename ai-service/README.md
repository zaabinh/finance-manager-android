# ai-service

FastAPI service behind Spring Boot (internal only). Contract: `docs/api/AI_CONTRACT.md` §6.1.

## Run / test
```
python -m venv .venv && .venv/Scripts/python -m pip install -e ".[dev]"   # Linux/macOS: .venv/bin/python
AI_INTERNAL_TOKEN=<32+ bytes> .venv/Scripts/python -m uvicorn --factory app.main:create_app --port 8000
.venv/Scripts/python -m pytest -q     # offline: mock provider + httpx MockTransport
```
Docker: `docker build -t ai-service . && docker run -e AI_INTERNAL_TOKEN=... -p 8000:8000 ai-service`

## Env
| Name | Default | Notes |
| --- | --- | --- |
| `AI_INTERNAL_TOKEN` | required | >= 32 bytes, checked at startup; sent as `X-Internal-Token` |
| `LLM_PROVIDER` | `mock` | `mock` or `openai_compat` |
| `LLM_BASE_URL` | empty | e.g. `https://generativelanguage.googleapis.com/v1beta/openai/` |
| `LLM_MODEL` | empty | provider model id |
| `LLM_API_KEY` | empty | never logged |
| `LLM_TIMEOUT_SECONDS` | `30` | |
