from ..schemas import DraftResult, VoiceRequest, VoiceResponse
from .common import load_prompt, run_validated, schema_of

VERSION = "voice-v1"


async def run(provider, model_id: str, req: VoiceRequest) -> VoiceResponse:
    user = (
        f"<context>{req.context.model_dump_json()}</context>\n"
        f"<transcript>{req.transcript}</transcript>\n"
        f"<alternatives>{req.alternatives}</alternatives>"
    )
    schema = schema_of("voice", DraftResult)
    res = await run_validated(
        lambda u: provider.generate_json(load_prompt(VERSION), u, schema),
        DraftResult.model_validate, user,
    )
    if res.draft:
        res.draft.source = "VOICE"
    return VoiceResponse(**res.model_dump(), model=model_id, promptVersion=VERSION)
