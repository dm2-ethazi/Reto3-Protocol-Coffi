"""`POST /auth/token`: canjea usuario y contraseña por su token (`API_USERS`).

La ruta es pública porque emite el token; una credencial mala responde 401 sin decir
si el usuario existe. `API_TOKENS` sigue siendo la vía principal del contrato §3.
"""

import logging
from typing import Annotated

from fastapi import APIRouter, Depends

from app.api.deps import get_app_settings
from app.core.config import Settings
from app.core.errors import UnauthorizedError
from app.core.security import verificar_password
from app.models.auth import Credenciales, TokenEmitido
from app.models.errors import ErrorResponse

logger = logging.getLogger("anuario.auth")

router = APIRouter(tags=["autenticación"])


@router.post(
    "/auth/token",
    response_model=TokenEmitido,
    summary="Canjea usuario y contraseña por un token",
    description=(
        "Extensión opcional: si `API_USERS` tiene usuarios, devuelve el token de ese "
        "usuario y sus permisos. Los tokens de `API_TOKENS` siguen funcionando sin este "
        "paso. La ruta es pública porque emite el token; una credencial mala responde 401."
    ),
    responses={401: {"model": ErrorResponse, "description": "Credenciales incorrectas"}},
)
def emitir_token(
    credenciales: Credenciales,
    settings: Annotated[Settings, Depends(get_app_settings)],
) -> TokenEmitido:
    """Comprueba la contraseña con PBKDF2 y devuelve el token configurado."""

    nombre = credenciales.usuario.strip()
    usuario = settings.api_users.get(nombre)
    password = credenciales.password.get_secret_value()
    if usuario is None or not verificar_password(password, usuario.password_hash):
        raise UnauthorizedError("Usuario o contraseña incorrectos")
    logger.info("token_emitido", extra={"usuario": nombre, "cliente": nombre})
    return TokenEmitido(
        token=usuario.token.get_secret_value(),
        cliente=nombre,
        scopes=list(usuario.scopes),
    )
