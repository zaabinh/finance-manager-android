import json

from fastapi import APIRouter, Depends, FastAPI, File, Form, Request, UploadFile
from fastapi.exceptions import RequestValidationError
from fastapi.responses import JSONResponse
from pydantic import ValidationError

from .config import Settings
from .errors import AIError
from .pipelines import chat, receipt, voice
from .providers.mock import MockProvider
from .providers.openai_compat import OpenAICompatProvider
from .schemas import ChatRequest, Context, ReceiptResponse, VoiceRequest, VoiceResponse
from .security import make_token_dependency

MAX_IMAGE_BYTES = 7 * 1024 * 1024


def create_app(settings: Settings | None = None, provider=None) -> FastAPI:
    settings = settings or Settings()
    settings.check_startup()
    if provider is None:
        provider = MockProvider() if settings.llm_provider == "mock" else OpenAICompatProvider(settings)
    app = FastAPI(title="ai-service")
    model_id = settings.model_id

    @app.exception_handler(AIError)
    async def _ai_error(_: Request, e: AIError):
        return JSONResponse({"error": e.error, "message": e.message}, status_code=e.status)

    @app.exception_handler(RequestValidationError)
    async def _validation(_: Request, e: RequestValidationError):
        # message lists locations/types only, never submitted values (may be user content)
        msg = "; ".join(".".join(str(p) for p in x["loc"]) + ": " + x["type"] for x in e.errors())
        return JSONResponse({"error": "VALIDATION", "message": msg[:500]}, status_code=422)

    @app.get("/health")
    async def health():
        return {"status": "UP", "provider": settings.llm_provider, "model": model_id.split("/", 1)[1]}

    r = APIRouter(prefix="/internal/v1",
                  dependencies=[Depends(make_token_dependency(settings.ai_internal_token.get_secret_value()))])

    @r.post("/voice/extract", response_model=VoiceResponse)
    async def voice_extract(req: VoiceRequest):
        return await voice.run(provider, model_id, req)

    @r.post("/receipts/extract", response_model=ReceiptResponse)
    async def receipts_extract(image: UploadFile = File(...), context: str = Form(...)):
        try:
            ctx = Context.model_validate(json.loads(context))
        except (ValueError, ValidationError):
            raise AIError(422, "VALIDATION", "context part is not a valid Context JSON") from None
        data = await image.read(MAX_IMAGE_BYTES + 1)  # in memory only, never written to disk
        if len(data) > MAX_IMAGE_BYTES:
            raise AIError(413, "IMAGE_TOO_LARGE", "image exceeds 7 MB")
        if not data:
            raise AIError(422, "VALIDATION", "image part is empty")
        return await receipt.run(provider, model_id, data, image.content_type or "image/jpeg", ctx)

    @r.post("/chat/turn")
    async def chat_turn(req: ChatRequest):
        return await chat.run(provider, model_id, req)

    app.include_router(r)
    return app
