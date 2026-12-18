"""Autenticación y gestión de usuarios (`/auth/token` y `/auth/users`).

- `POST /auth/token` es pública: canjea usuario y contraseña por el token fijo de la
  cuenta (tabla `usuario`; `API_USERS` sigue valiendo como compatibilidad).
- `/auth/users` exige un token con permiso admin: listar, crear, cambiar contraseña o
  rol, activar/desactivar, rotar el token y borrar cuentas.
"""

import logging
from collections.abc import Iterator
from typing import Annotated, Any

import psycopg
from fastapi import APIRouter, Depends, Request, Response, status

from app.api.deps import get_app_settings
from app.core.config import Settings
from app.core.errors import UnauthorizedError
from app.core.security import (
    ClientIdentity,
    Scope,
    get_current_client,
    verificar_password,
)
from app.models.auth import (
    Credenciales,
    TokenEmitido,
    UsuarioCambio,
    UsuarioCreado,
    UsuarioNuevo,
    UsuarioPublico,
)
from app.models.errors import ErrorResponse
from app.repositories.conexion import Conexion, conectar
from app.services.usuarios import ServicioUsuarios, rol_de_scopes, scopes_de_rol

logger = logging.getLogger("anuario.auth")

router = APIRouter(tags=["autenticación"])


def get_conexion_auth(request: Request) -> Iterator[Conexion]:
    """Conexión por petición para `/auth/users`; sin PostgreSQL la ruta da 503."""

    from app.core.errors import PersistenceIncompleteError

    settings = get_app_settings(request)
    if not settings.database_url:
        raise PersistenceIncompleteError("DATABASE_URL no está configurada")
    conexion = conectar(settings.database_url)
    try:
        yield conexion
    finally:
        conexion.close()


def get_servicio_usuarios(
    conexion: Annotated[Conexion, Depends(get_conexion_auth)],
) -> ServicioUsuarios:
    """Servicio de usuarios sobre la conexión de la petición."""

    return ServicioUsuarios(conexion)


def exigir_admin(
    cliente: Annotated[ClientIdentity, Depends(get_current_client)],
) -> ClientIdentity:
    """Solo un token con permiso admin puede gestionar usuarios."""

    if not cliente.puede(Scope.ADMIN):
        from app.core.errors import ScopeRequiredError

        raise ScopeRequiredError(cliente.name, Scope.ADMIN)
    return cliente


@router.post(
    "/auth/token",
    response_model=TokenEmitido,
    summary="Canjea usuario y contraseña por un token",
    description=(
        "Devuelve el token fijo, el rol y los permisos de la cuenta. Primero busca en la "
        "tabla `usuario`; si no existe, mira `API_USERS` como compatibilidad. La ruta es "
        "pública porque emite el token; una credencial mala responde 401."
    ),
    responses={401: {"model": ErrorResponse, "description": "Credenciales incorrectas"}},
)
def emitir_token(
    credenciales: Credenciales,
    request: Request,
    settings: Annotated[Settings, Depends(get_app_settings)],
) -> TokenEmitido:
    """Comprueba la contraseña con PBKDF2 y devuelve el token configurado o de la base."""

    nombre = credenciales.usuario.strip()
    password = credenciales.password.get_secret_value()

    if settings.database_url:
        conexion: psycopg.Connection[dict[str, Any]] | None = None
        try:
            conexion = conectar(settings.database_url)
            guardado = ServicioUsuarios(conexion).iniciar_sesion(nombre, password)
        except Exception:
            logger.exception("login_sin_consulta_de_usuarios")
            guardado = None
        finally:
            if conexion is not None:
                conexion.close()
        if guardado is not None:
            logger.info("token_emitido", extra={"usuario": guardado.usuario, "cliente": "desktop"})
            return TokenEmitido(
                token=guardado.token,
                cliente=guardado.usuario,
                scopes=scopes_de_rol(guardado.rol),
                rol=guardado.rol,
            )

    usuario = settings.api_users.get(nombre)
    if usuario is None or not verificar_password(password, usuario.password_hash):
        raise UnauthorizedError("Usuario o contraseña incorrectos")
    scopes = frozenset(Scope(scope) for scope in usuario.scopes)
    logger.info("token_emitido", extra={"usuario": nombre, "cliente": nombre})
    return TokenEmitido(
        token=usuario.token.get_secret_value(),
        cliente=nombre,
        scopes=list(usuario.scopes),
        rol=rol_de_scopes(scopes),
    )


@router.get(
    "/auth/users",
    response_model=list[UsuarioPublico],
    summary="Lista los usuarios con contraseña",
    description="Solo un token admin. No devuelve contraseñas ni tokens.",
    responses={
        401: {"model": ErrorResponse, "description": "Token ausente o inválido"},
        403: {"model": ErrorResponse, "description": "Hace falta rol admin"},
    },
)
def listar_usuarios(
    _: Annotated[ClientIdentity, Depends(exigir_admin)],
    servicio: Annotated[ServicioUsuarios, Depends(get_servicio_usuarios)],
) -> list[UsuarioPublico]:
    """Devuelve todas las cuentas sin contraseña ni token."""

    return servicio.listar()


@router.post(
    "/auth/users",
    status_code=status.HTTP_201_CREATED,
    response_model=UsuarioCreado,
    summary="Crea un usuario con contraseña y rol",
    description=(
        "Solo un token admin. La contraseña debe tener al menos 8 caracteres; el rol es "
        "`admin` o `basico`. Devuelve el token fijo de la cuenta una vez para entregarla. "
        "No admite `protegido`: la cuenta protegida solo la crea el arranque."
    ),
    responses={
        400: {"model": ErrorResponse, "description": "Datos inválidos"},
        401: {"model": ErrorResponse, "description": "Token ausente o inválido"},
        403: {"model": ErrorResponse, "description": "Hace falta rol admin"},
        409: {"model": ErrorResponse, "description": "El usuario ya existe"},
    },
)
def crear_usuario(
    datos: UsuarioNuevo,
    _: Annotated[ClientIdentity, Depends(exigir_admin)],
    servicio: Annotated[ServicioUsuarios, Depends(get_servicio_usuarios)],
    conexion: Annotated[Conexion, Depends(get_conexion_auth)],
) -> UsuarioCreado:
    """Crea la cuenta, confirma la transacción y devuelve su token fijo."""

    try:
        creado = servicio.crear(datos)
    except Exception:
        conexion.rollback()
        raise
    conexion.commit()
    logger.info("usuario_creado", extra={"usuario": creado.usuario, "rol": creado.rol})
    return creado


@router.patch(
    "/auth/users/{usuario}",
    response_model=UsuarioPublico,
    summary="Cambia contraseña, rol o estado de un usuario",
    description=(
        "Solo un token admin. Acepta `password` (mínimo 8), `rol` y `activo`. No deja "
        "quedarse sin ningún administrador activo. La cuenta protegida responde 403 "
        "`USER_PROTECTED`, también si la pide ella misma."
    ),
    responses={
        400: {"model": ErrorResponse, "description": "Datos inválidos"},
        401: {"model": ErrorResponse, "description": "Token ausente o inválido"},
        403: {
            "model": ErrorResponse,
            "description": "Hace falta rol admin, o la cuenta es la protegida (USER_PROTECTED)",
        },
        404: {"model": ErrorResponse, "description": "El usuario no existe"},
    },
)
def cambiar_usuario(
    usuario: str,
    cambios: UsuarioCambio,
    cliente: Annotated[ClientIdentity, Depends(exigir_admin)],
    servicio: Annotated[ServicioUsuarios, Depends(get_servicio_usuarios)],
    conexion: Annotated[Conexion, Depends(get_conexion_auth)],
) -> UsuarioPublico:
    """Aplica el cambio y devuelve la cuenta actualizada (sin token)."""

    try:
        actualizado = servicio.actualizar(usuario, cambios, actor=cliente.name)
    except Exception:
        conexion.rollback()
        raise
    conexion.commit()
    logger.info(
        "usuario_actualizado",
        extra={"usuario": actualizado.usuario, "campos": list(cambios.model_fields_set)},
    )
    return actualizado


@router.post(
    "/auth/users/{usuario}/token",
    response_model=UsuarioCreado,
    summary="Rota el token fijo de un usuario",
    description=(
        "Solo un token admin. Devuelve la cuenta con el token nuevo en claro. La cuenta "
        "protegida responde 403 `USER_PROTECTED`."
    ),
    responses={
        401: {"model": ErrorResponse, "description": "Token ausente o inválido"},
        403: {
            "model": ErrorResponse,
            "description": "Hace falta rol admin, o la cuenta es la protegida (USER_PROTECTED)",
        },
        404: {"model": ErrorResponse, "description": "El usuario no existe"},
    },
)
def rotar_token(
    usuario: str,
    cliente: Annotated[ClientIdentity, Depends(exigir_admin)],
    servicio: Annotated[ServicioUsuarios, Depends(get_servicio_usuarios)],
    conexion: Annotated[Conexion, Depends(get_conexion_auth)],
) -> UsuarioCreado:
    """Sustituye el token anterior por uno nuevo y lo devuelve."""

    try:
        renovado = servicio.rotar_token(usuario, actor=cliente.name)
    except Exception:
        conexion.rollback()
        raise
    conexion.commit()
    logger.info("usuario_token_rotado", extra={"usuario": renovado.usuario})
    return renovado


@router.delete(
    "/auth/users/{usuario}",
    status_code=status.HTTP_204_NO_CONTENT,
    summary="Borra un usuario",
    description=(
        "Solo un token admin. No permite borrar al último administrador activo. La cuenta "
        "protegida responde 403 `USER_PROTECTED`."
    ),
    responses={
        204: {"description": "Usuario borrado"},
        400: {"model": ErrorResponse, "description": "Se quedaría sin administradores"},
        401: {"model": ErrorResponse, "description": "Token ausente o inválido"},
        403: {
            "model": ErrorResponse,
            "description": "Hace falta rol admin, o la cuenta es la protegida (USER_PROTECTED)",
        },
        404: {"model": ErrorResponse, "description": "El usuario no existe"},
    },
)
def borrar_usuario(
    usuario: str,
    cliente: Annotated[ClientIdentity, Depends(exigir_admin)],
    servicio: Annotated[ServicioUsuarios, Depends(get_servicio_usuarios)],
    conexion: Annotated[Conexion, Depends(get_conexion_auth)],
) -> Response:
    """Borra la cuenta si queda algún administrador activo."""

    try:
        servicio.borrar(usuario, actor=cliente.name)
    except Exception:
        conexion.rollback()
        raise
    conexion.commit()
    logger.info("usuario_borrado", extra={"usuario": usuario})
    return Response(status_code=status.HTTP_204_NO_CONTENT)
