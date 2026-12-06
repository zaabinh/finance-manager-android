from ..schemas import Context, ReceiptResponse, ReceiptResult
from ..receipt_rules import apply_rules
from .common import load_prompt, run_validated, schema_of

VERSION = "receipt-v2"


async def run(provider, model_id: str, image: bytes, content_type: str, ctx: Context) -> ReceiptResponse:
    user = f"<context>{ctx.model_dump_json()}</context>\nExtract the receipt in the attached image."
    schema = schema_of("receipt", ReceiptResult)
    res = await run_validated(
        lambda u: provider.generate_json(load_prompt(VERSION), u, schema, images=[(image, content_type)]),
        ReceiptResult.model_validate, user,
    )
    res = apply_rules(res)
    return ReceiptResponse(**res.model_dump(), model=model_id, promptVersion=VERSION)
