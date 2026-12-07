from typing import Literal

from pydantic import SecretStr
from pydantic_settings import BaseSettings, SettingsConfigDict


class Settings(BaseSettings):
    model_config = SettingsConfigDict(env_file=".env", extra="ignore")

    llm_provider: Literal["mock", "openai_compat"] = "mock"
    llm_api_key: SecretStr = SecretStr("")
    llm_base_url: str = ""
    llm_model: str = ""
    llm_timeout_seconds: float = 30
    ai_internal_token: SecretStr  # required: no default

    def check_startup(self) -> None:
        if len(self.ai_internal_token.get_secret_value().encode()) < 32:
            raise RuntimeError("AI_INTERNAL_TOKEN must be at least 32 bytes")

    @property
    def model_id(self) -> str:
        return f"{self.llm_provider}/{self.llm_model or ('mock-1' if self.llm_provider == 'mock' else 'unset')}"
