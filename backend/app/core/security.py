"""Autenticación por Bearer con un token propio por cliente (§3.1).

Los tokens salen de `API_TOKENS` y se comparan con `hmac.compare_digest` para que el tiempo
de respuesta no delate cuántos caracteres coinciden.
"""

import hmac
from dataclasses import dataclass
from typing import Annotated

from fastapi import Depends, Request
from fastapi.security import HTTPAuthorizationCredentials, HTTPBearer

from app.api.deps import get_app_settings
from app.core.errors import UnauthorizedError

bearer_scheme = HTTPBearer(
    auto_error=False,
    scheme_name="BearerAuth",
    description="Token propio de cada cliente: android, desktop o unity",
)


@dataclass(frozen=True)
class ClientIdentity:
    """Cliente autenticado."""

    name: str


async def get_current_client(
    request: Request,
    credentials: Annotated[
        HTTPAuthorizationCredentials | None,
        Depends(bearer_scheme),
    ],
) -> ClientIdentity:
    """Valida el Bearer contra API_TOKENS y deja el cliente en el estado."""

    token = credentials.credentials.strip() if credentials is not None else ""
    if not token:
        raise UnauthorizedError()

    for name, expected in get_app_settings(request).api_tokens.items():
        if hmac.compare_digest(token, expected):
            request.state.client = name
            return ClientIdentity(name=name)

    raise UnauthorizedError()
