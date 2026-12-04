from pathlib import Path

from pydantic import BaseModel

from ..errors import AIError
from ..schemas import RawDraft

PROMPTS = Path(__file__).resolve().parent.parent / "prompts"


def load_prompt(version: str) -> str:
    return (PROMPTS / f"{version}.md").read_text(encoding="utf-8")


async def run_validated(call, parse, user: str):
    """call(user)->raw; parse(raw)->result (raises ValueError). One retry with the error appended."""
    for attempt in (0, 1):
        try:
            raw, _usage = await call(user)
            return parse(raw)
        except ValueError as e:
            if attempt == 1:
                raise AIError(502, "BAD_OUTPUT", "Model output failed validation after retry") from None
            user = f"{user}\n\nPrevious output was invalid: {str(e)[:1500]}\nReturn corrected output only."


def schema_of(name: str, model: type[BaseModel]) -> dict:
    return {"name": name, "schema": model.model_json_schema()}


def flag_amount(d: RawDraft) -> None:
    """Deterministic check disagreed with the model: amount goes to uncertainFields for user review."""
    if "amountMinor" in d.missingFields:
        d.missingFields.remove("amountMinor")
    if "amountMinor" not in d.uncertainFields:
        d.uncertainFields.append("amountMinor")
