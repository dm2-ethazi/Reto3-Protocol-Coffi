"""Autenticación por Bearer con un token propio por cliente (§3.1).

Los tokens salen de `API_TOKENS` y se comparan con `hmac.compare_digest` para que el tiempo
de respuesta no delate cuántos caracteres coinciden.
"""

import hmac
import logging
from dataclasses import dataclass
from enum import StrEnum
from typing import Annotated

from fastapi import Depends, Request
from fastapi.security import HTTPAuthorizationCredentials, HTTPBearer

from app.api.deps import get_app_settings
from app.core.config import Settings
from app.core.errors import ScopeRequiredError, UnauthorizedError

logger = logging.getLogger("anuario.security")

bearer_scheme = HTTPBearer(
    auto_error=False,
    scheme_name="BearerAuth",
    description="Token propio de cada cliente: android, desktop o unity",
)


class Scope(StrEnum):
    """Permiso que puede tener un token de cliente."""

    READ = "read"
    WRITE = "write"
    ADMIN = "admin"


TODOS_LOS_SCOPES: frozenset[Scope] = frozenset(Scope)

# Rutas que no se tocan con un token de escritura: reescriben capas enteras.
RUTAS_ADMIN = ("/imports", "/snapshots", "/persistence/run")


def scope_requerido(metodo: str, ruta: str) -> Scope:
    """Permiso mínimo que exige la petición, según su método y su ruta.

    `read` para toda consulta, `admin` para importar, snapshotear y las ejecuciones de
    persistencia, y `write` para el resto de altas, cambios y borrados.
    """

    if metodo in ("GET", "HEAD", "OPTIONS"):
        return Scope.READ
    camino = ruta.removeprefix("/api/v1") or "/"
    if camino == "/persistence/run" or camino.startswith(RUTAS_ADMIN):
        return Scope.ADMIN
    return Scope.WRITE


def scopes_de(settings: Settings, cliente: str) -> frozenset[Scope]:
    """Scopes del cliente; si `API_SCOPES` no lo menciona, conserva todos (compatibilidad)."""

    configurados = settings.api_scopes.get(cliente)
    if configurados is None:
        return TODOS_LOS_SCOPES
    return frozenset(Scope(scope) for scope in configurados)


@dataclass(frozen=True)
class ClientIdentity:
    """Cliente autenticado y los permisos de su token."""

    name: str
    scopes: frozenset[Scope] = TODOS_LOS_SCOPES

    def puede(self, scope: Scope) -> bool:
        return scope in self.scopes


async def get_current_client(
    request: Request,
    credentials: Annotated[
        HTTPAuthorizationCredentials | None,
        Depends(bearer_scheme),
    ],
) -> ClientIdentity:
    """Valida el Bearer contra API_TOKENS y comprueba el permiso de la ruta."""

    token = credentials.credentials.strip() if credentials is not None else ""
    if not token:
        raise UnauthorizedError()

    settings = get_app_settings(request)
    for name, expected in settings.api_tokens.items():
        if hmac.compare_digest(token, expected):
            identidad = ClientIdentity(name=name, scopes=scopes_de(settings, name))
            requerido = scope_requerido(request.method, request.url.path)
            if not identidad.puede(requerido):
                logger.warning(
                    "token_sin_permiso",
                    extra={
                        "cliente": name,
                        "scope": requerido.value,
                        "metodo": request.method,
                        "ruta": request.url.path,
                    },
                )
                raise ScopeRequiredError(name, requerido)
            request.state.client = name
            return identidad

    raise UnauthorizedError()
