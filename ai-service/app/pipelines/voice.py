import json

from ..normalize import local_today, parse_amount, resolve_date
from ..schemas import DraftResult, RawDraft, VoiceRequest, VoiceResponse
from .common import load_prompt, run_validated, schema_of

VERSION = "voice-v2"


def _flag_amount(d: RawDraft) -> None:
    if "amountMinor" in d.missingFields:
        d.missingFields.remove("amountMinor")
    if "amountMinor" not in d.uncertainFields:
        d.uncertainFields.append("amountMinor")


async def run(provider, model_id: str, req: VoiceRequest) -> VoiceResponse:
    ctx = req.context
    amount = parse_amount(req.transcript)
    day = resolve_date(req.transcript, ctx.referenceTime, ctx.timeZone)
    parsed = {"amountCandidates": amount.candidates, "amountAmbiguous": amount.ambiguous,
              "date": day.isoformat() if day else None}
    user = (
        f"<context>{ctx.model_dump_json()}</context>\n"
        f"<transcript>{req.transcript}</transcript>\n"
        f"<alternatives>{req.alternatives}</alternatives>\n"
        f"<parsed>{json.dumps(parsed)}</parsed>"
    )
    schema = schema_of("voice", DraftResult)
    res = await run_validated(
        lambda u: provider.generate_json(load_prompt(VERSION), u, schema),
        DraftResult.model_validate, user,
    )
    if d := res.draft:
        d.source = "VOICE"
        if amount.ambiguous:  # locked decision: vague slang / two amounts / retraction -> abstain
            d.amountMinor = None
            _flag_amount(d)
        elif amount.value is not None and d.amountMinor != amount.value:
            _flag_amount(d)  # disagreement: keep the model's value (it sees negation/context), user reviews
        if day:
            d.hints.date = day.isoformat()
        elif d.hints.date is None:
            d.hints.date = local_today(ctx.referenceTime, ctx.timeZone).isoformat()
    return VoiceResponse(**res.model_dump(), model=model_id, promptVersion=VERSION)
