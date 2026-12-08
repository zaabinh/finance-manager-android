import hmac

from fastapi import Header

from .errors import AIError


def make_token_dependency(token: str):
    expected = token.encode()

    def require_token(x_internal_token: str | None = Header(default=None)) -> None:
        if x_internal_token is None or not hmac.compare_digest(x_internal_token.encode(), expected):
            raise AIError(401, "UNAUTHORIZED", "Missing or invalid X-Internal-Token")

    return require_token
