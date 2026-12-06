from typing import Any, Protocol

Usage = dict[str, Any]


class Provider(Protocol):
    async def generate_json(
        self, system: str, user: str, json_schema: dict, images: list[tuple[bytes, str]] | None = None
    ) -> tuple[dict, Usage]:
        """json_schema = {"name": str, "schema": dict}. images = [(bytes, content_type)]."""

    async def chat_with_tools(
        self, system: str, user: str, tools: list[dict]
    ) -> tuple[dict, Usage]:
        """Returns {"tool_calls": [{"name","args"}]} or {"content": str}."""
