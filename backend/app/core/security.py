"""Autenticación por sesión temporal o token de cliente y permisos por ruta."""

import hashlib
import hmac
import logging
import re
import secrets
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

    `read` para consultas ordinarias, `admin` para importar, gestionar copias, ejecutar
    persistencia y gestionar usuarios, y `write` para el resto de altas,
    cambios y borrados.
    """

    camino = ruta.removeprefix("/api/v1") or "/"
    if (
        camino.startswith("/snapshots")
        or camino == "/auth/users"
        or camino.startswith("/auth/users/")
    ):
        return Scope.ADMIN
    if metodo in ("GET", "HEAD", "OPTIONS"):
        return Scope.READ
    if camino == "/persistence/run" or camino.startswith(RUTAS_ADMIN):
        return Scope.ADMIN
    return Scope.WRITE


def scopes_de(settings: Settings, cliente: str) -> frozenset[Scope]:
    """Scopes del cliente; si `API_SCOPES` no lo menciona, solo lee."""

    configurados = settings.api_scopes.get(cliente)
    if configurados is None:
        return frozenset({Scope.READ})
    if cliente.casefold() == "unity":
        return frozenset({Scope.READ}) if "read" in configurados else frozenset()
    return frozenset(Scope(scope) for scope in configurados)


def hash_password(password: str, *, iterations: int = 600_000) -> str:
    """Deriva un hash PBKDF2 con sal aleatoria."""

    salt = secrets.token_bytes(16)
    digest = hashlib.pbkdf2_hmac("sha256", password.encode("utf-8"), salt, iterations)
    return f"pbkdf2_sha256${iterations}${salt.hex()}${digest.hex()}"


def verificar_password(password: str, almacenado: str) -> bool:
    """Comprueba una contraseña contra el hash PBKDF2 en tiempo constante."""

    try:
        algoritmo, iteraciones, salt, esperado = almacenado.split("$")
        if algoritmo != "pbkdf2_sha256":
            return False
        derivado = hashlib.pbkdf2_hmac(
            "sha256",
            password.encode("utf-8"),
            bytes.fromhex(salt),
            int(iteraciones),
        )
    except (TypeError, ValueError):
        return False
    return hmac.compare_digest(derivado.hex(), esperado)


@dataclass(frozen=True)
class ClientIdentity:
    """Cliente autenticado y los permisos de su token."""

    name: str
    scopes: frozenset[Scope] = TODOS_LOS_SCOPES
    rol: str = ""
    sesion_hash: str | None = None

    def puede(self, scope: Scope) -> bool:
        """Indica si el cliente posee el permiso."""
        return scope in self.scopes


def _autorizar(request: Request, identidad: ClientIdentity) -> ClientIdentity:
    """Comprueba el permiso de la ruta y deja el cliente en el estado de la petición."""

    ruta = request.scope["path"]
    requerido = scope_requerido(request.method, ruta)
    if (
        identidad.sesion_hash is None
        and identidad.name.casefold() == "unity"
        and not re.fullmatch(r"/api/v1/characters(?:/[^/]+(?:/media/[^/]+)?)?", ruta)
        and requerido == Scope.READ
    ):
        raise ScopeRequiredError(identidad.name, Scope.ADMIN)
    if not identidad.puede(requerido):
        logger.warning(
            "token_sin_permiso",
            extra={
                "cliente": identidad.name,
                "scope": requerido.value,
                "metodo": request.method,
                "ruta": request.url.path,
            },
        )
        raise ScopeRequiredError(identidad.name, requerido)
    request.state.client = identidad.name
    return identidad


def get_current_client(
    request: Request,
    credentials: Annotated[
        HTTPAuthorizationCredentials | None,
        Depends(bearer_scheme),
    ],
) -> ClientIdentity:
    """Valida el Bearer contra API_TOKENS o sesiones y comprueba el permiso de la ruta."""

    token = credentials.credentials.strip() if credentials is not None else ""
    if not token:
        raise UnauthorizedError()

    settings = get_app_settings(request)
    for name, expected in settings.api_tokens.items():
        if hmac.compare_digest(token.encode(), expected.encode()):
            scopes = scopes_de(settings, name)
            return _autorizar(
                request,
                ClientIdentity(
                    name=name,
                    scopes=scopes,
                    rol="admin" if Scope.ADMIN in scopes else "basico",
                ),
            )

    # Usuarios con contraseña de la tabla `usuario` (app Java de escritorio).
    if settings.database_url:
        from app.services.usuarios import (  # evita import circular
            SCOPES_POR_ROL,
            usuario_por_token,
        )

        try:
            guardado = usuario_por_token(settings, token)
        except Exception:
            logger.exception("token_sin_consulta_de_usuarios")
            guardado = None
        if guardado is not None and guardado.activo:
            return _autorizar(
                request,
                ClientIdentity(
                    name=guardado.usuario,
                    scopes=frozenset(Scope(scope) for scope in SCOPES_POR_ROL[guardado.rol]),
                    rol=guardado.rol,
                    sesion_hash=hashlib.sha256(token.encode()).hexdigest(),
                ),
            )

    raise UnauthorizedError()
