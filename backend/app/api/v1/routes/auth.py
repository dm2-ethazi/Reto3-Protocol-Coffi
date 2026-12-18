"""Autenticación por sesión y administración de cuentas."""

import logging
from collections.abc import Iterator
from datetime import timedelta
from typing import Annotated

from fastapi import APIRouter, Depends, Request, Response, status

from app.api.deps import get_app_settings
from app.core.config import Settings
from app.core.errors import UnauthorizedError
from app.core.security import (
    ClientIdentity,
    Scope,
    get_current_client,
)
from app.models.auth import (
    Credenciales,
    TokenEmitido,
    UsuarioCambio,
    UsuarioNuevo,
    UsuarioPublico,
)
from app.models.errors import ErrorResponse
from app.repositories.conexion import Conexion, conectar
from app.services.usuarios import ServicioUsuarios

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
    responses={401: {"model": ErrorResponse, "description": "Credenciales incorrectas"}},
)
def emitir_token(
    credenciales: Credenciales,
    settings: Annotated[Settings, Depends(get_app_settings)],
    response: Response,
) -> TokenEmitido:
    """Emite una sesión independiente con caducidad absoluta."""
    if settings.database_url:
        duracion = (
            timedelta(days=settings.sesion_recordar_dias)
            if credenciales.recordar
            else timedelta(hours=settings.sesion_horas)
        )
        conexion = conectar(settings.database_url)
        try:
            emitido = ServicioUsuarios(conexion).iniciar_sesion(
                credenciales.usuario.strip(), credenciales.password.get_secret_value(), duracion
            )
            if emitido:
                conexion.commit()
                response.headers["Cache-Control"] = "no-store"
                return emitido
        finally:
            conexion.close()
    raise UnauthorizedError("Usuario o contraseña incorrectos")


@router.post("/auth/logout", status_code=204)
def cerrar_sesion(
    cliente: Annotated[ClientIdentity, Depends(get_current_client)],
    settings: Annotated[Settings, Depends(get_app_settings)],
) -> Response:
    """Revoca la sesión usada por esta petición."""
    if not cliente.sesion_hash or not settings.database_url:
        raise UnauthorizedError()
    conexion = conectar(settings.database_url)
    try:
        ServicioUsuarios(conexion).cerrar(cliente.sesion_hash)
        conexion.commit()
    finally:
        conexion.close()
    return Response(status_code=204)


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
    response_model=UsuarioPublico,
    summary="Crea un usuario con contraseña y rol",
    description=(
        "Solo un token admin. La contraseña debe tener al menos 8 caracteres; el rol es "
        "`admin` o `basico`. "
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
) -> UsuarioPublico:
    """Crea la cuenta, confirma la transacción y devuelve los datos públicos."""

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


@router.delete("/auth/users/{usuario}/sessions", status_code=204)
def revocar_sesiones(
    usuario: str,
    _: Annotated[ClientIdentity, Depends(exigir_admin)],
    servicio: Annotated[ServicioUsuarios, Depends(get_servicio_usuarios)],
    conexion: Annotated[Conexion, Depends(get_conexion_auth)],
) -> Response:
    """Revoca todas las sesiones de la cuenta indicada."""
    servicio.revocar(usuario)
    conexion.commit()
    return Response(status_code=204)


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
