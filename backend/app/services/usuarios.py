"""Reglas de las cuentas con contraseña de la app de escritorio (tabla `usuario`).

Los permisos salen del rol: `admin` puede leer, escribir, administrar (importar,
snapshots, persistencia) y gestionar usuarios; `basico` solo lee y edita personajes y
medios. Las contraseñas se guardan con PBKDF2 y cada cuenta tiene un token fijo que se
puede rotar. El primer arranque sin usuarios crea `admin` / `admln`.

Además, si el `.env` trae `ADMIN_PROTEGIDO_PASSWORD`, cada arranque crea o repara una
cuenta administradora protegida (migración 015): la API no la edita, rota ni borra, y la
base de datos tampoco deja tocarla salvo al propio arranque.
"""

from __future__ import annotations

import logging
import secrets
from collections.abc import Callable

from app.core.config import Settings
from app.core.errors import UserNotFoundError, UserProtectedError, ValidationFailedError
from app.core.security import Scope, hash_password, verificar_password
from app.models.auth import (
    UsuarioCambio,
    UsuarioCreado,
    UsuarioGuardado,
    UsuarioNuevo,
    UsuarioPublico,
)
from app.repositories.conexion import Conexion, conectar
from app.repositories.usuarios import RepositorioUsuarios

#: Permisos de cada rol del anuario.
SCOPES_POR_ROL: dict[str, tuple[str, ...]] = {
    "admin": ("read", "write", "admin"),
    "basico": ("read", "write"),
}

#: Credenciales del primer arranque; se documentan y se recomienda cambiarlas.
ADMIN_INICIAL = "admin"
PASSWORD_INICIAL = "admln"

logger = logging.getLogger("anuario.usuarios")

#: Longitud mínima de una contraseña nueva por API.
MIN_PASSWORD = 8


def scopes_de_rol(rol: str) -> list[str]:
    """Scopes que corresponden a un rol; un rol desconocido solo puede leer."""

    return list(SCOPES_POR_ROL.get(rol, ("read",)))


def rol_de_scopes(scopes: list[str] | frozenset[Scope] | tuple[str, ...]) -> str:
    """Rol visible para el cliente: admin si tiene el scope admin; si no, basico."""

    valores = {str(scope).removeprefix("Scope.") for scope in scopes}
    valores |= {scope.value for scope in scopes if isinstance(scope, Scope)}
    return "admin" if "admin" in valores else "basico"


def publico(guardado: UsuarioGuardado) -> UsuarioPublico:
    """Recorta lo que no debe salir por la API (token)."""

    return UsuarioPublico(
        usuario=guardado.usuario,
        rol=guardado.rol,
        activo=guardado.activo,
        creado_en=guardado.creado_en,
        actualizado_en=guardado.actualizado_en,
        protegido=guardado.protegido,
    )


class ServicioUsuarios:
    """Casos de uso de los usuarios; usa la conexión de la petición o una propia."""

    def __init__(self, conexion: Conexion) -> None:
        """Recibe la conexión abierta y construye el repositorio sobre ella."""

        self._conexion = conexion
        self._repo = RepositorioUsuarios(conexion)

    def iniciar_sesion(self, usuario: str, password: str) -> UsuarioGuardado | None:
        """Devuelve la cuenta activa si la contraseña es correcta; si no, None."""

        guardado = self._repo.por_nombre(usuario)
        if guardado is None or not guardado.activo:
            return None
        almacenado = self._repo.hash_de(guardado.usuario)
        if almacenado is None or not verificar_password(password, almacenado):
            return None
        return guardado

    def por_token(self, token: str) -> UsuarioGuardado | None:
        """Cuenta activa dueña del token, o None."""

        guardado = self._repo.por_token(token)
        if guardado is None or not guardado.activo:
            return None
        return guardado

    def listar(self) -> list[UsuarioPublico]:
        """Todas las cuentas sin token ni contraseña."""

        return [publico(guardado) for guardado in self._repo.listar()]

    def crear(self, datos: UsuarioNuevo) -> UsuarioCreado:
        """Alta con contraseña PBKDF2 y token fijo nuevo."""

        password = datos.password.get_secret_value()
        if len(password) < MIN_PASSWORD:
            raise ValidationFailedError(
                f"la contraseña debe tener al menos {MIN_PASSWORD} caracteres"
            )
        guardado = self._repo.crear(
            usuario=datos.usuario,
            password_hash=hash_password(password),
            token=secrets.token_urlsafe(32),
            rol=datos.rol,
        )
        return UsuarioCreado(**publico(guardado).model_dump(), token=guardado.token)

    def actualizar(
        self, usuario: str, cambios: UsuarioCambio, *, actor: str | None = None
    ) -> UsuarioPublico:
        """Cambia contraseña, rol o estado; protege que quede algún admin activo."""

        actual = self._repo.por_nombre(usuario)
        if actual is None:
            raise UserNotFoundError(f"No existe el usuario «{usuario}»")
        if actual.protegido:
            raise UserProtectedError()
        columnas: dict[str, object] = {}
        if cambios.password is not None:
            password = cambios.password.get_secret_value()
            if len(password) < MIN_PASSWORD:
                raise ValidationFailedError(
                    f"la contraseña debe tener al menos {MIN_PASSWORD} caracteres"
                )
            columnas["password_hash"] = hash_password(password)
        if cambios.rol is not None:
            columnas["rol"] = cambios.rol
        if cambios.activo is not None:
            columnas["activo"] = cambios.activo
        if not columnas:
            raise ValidationFailedError("el PATCH no trae ningún campo que cambiar")

        pierde_admin = (
            actual.rol == "admin"
            and actual.activo
            and (cambios.rol not in (None, "admin") or cambios.activo is False)
        )
        if pierde_admin and actor is not None and actor.casefold() == actual.usuario.casefold():
            raise ValidationFailedError("no puedes quitarte a ti mismo el rol admin")
        if pierde_admin and self._repo.contar_admins_activos() <= 1:
            raise ValidationFailedError("debe quedar al menos un administrador activo")

        guardado = self._repo.actualizar(actual.usuario, columnas)
        if guardado is None:
            raise UserNotFoundError(f"No existe el usuario «{usuario}»")
        return publico(guardado)

    def rotar_token(self, usuario: str, *, actor: str | None = None) -> UsuarioCreado:
        """Genera un token nuevo y devuelve la cuenta con el token en claro."""

        actual = self._repo.por_nombre(usuario)
        if actual is None:
            raise UserNotFoundError(f"No existe el usuario «{usuario}»")
        if actual.protegido:
            raise UserProtectedError()
        guardado = self._repo.actualizar(actual.usuario, {"token": secrets.token_urlsafe(32)})
        if guardado is None:
            raise UserNotFoundError(f"No existe el usuario «{usuario}»")
        return UsuarioCreado(**publico(guardado).model_dump(), token=guardado.token)

    def borrar(self, usuario: str, *, actor: str | None = None) -> None:
        """Borra la cuenta; no permite quedarse sin administradores activos."""

        actual = self._repo.por_nombre(usuario)
        if actual is None:
            raise UserNotFoundError(f"No existe el usuario «{usuario}»")
        if actual.protegido:
            raise UserProtectedError()
        if actual.rol == "admin" and actual.activo and self._repo.contar_admins_activos() <= 1:
            raise ValidationFailedError("debe quedar al menos un administrador activo")
        self._repo.borrar(actual.usuario)


def asegurar_admin_inicial(settings: Settings) -> bool:
    """Crea `admin` / `admln` si la tabla está vacía; devuelve si lo ha creado."""

    if not settings.database_url:
        return False
    conexion = conectar(settings.database_url)
    try:
        repo = RepositorioUsuarios(conexion)
        repo.bloquear_arranque()
        if repo.contar() > 0:
            return False
        repo.crear(
            usuario=ADMIN_INICIAL,
            password_hash=hash_password(PASSWORD_INICIAL),
            token=secrets.token_urlsafe(32),
            rol="admin",
        )
        conexion.commit()
        return True
    except Exception:
        conexion.rollback()
        raise
    finally:
        conexion.close()


def asegurar_admin_protegido(settings: Settings) -> str:
    """Crea o repara la cuenta protegida del `.env`; devuelve qué ha pasado.

    Resultados: `omitida` (sin base o sin contraseña), `sin_cambios`, `creada`,
    `reparada` o `adoptada` (existía una cuenta normal con ese nombre: se le pone la
    contraseña del `.env` y un token nuevo). Si el nombre del `.env` cambia, la anterior
    deja de estar protegida y se desactiva. Todo ocurre en una transacción bajo cerrojo
    consultivo y con el ajuste local que permite tocar la cuenta; la contraseña no se
    escribe en ningún log.
    """

    if not settings.database_url:
        return "omitida"
    secreto = settings.admin_protegido_password
    if secreto is None:
        logger.warning("admin_protegido_sin_password")
        return "omitida"
    password = secreto.get_secret_value()
    nombre = settings.admin_protegido_usuario
    conexion = conectar(settings.database_url)
    try:
        repo = RepositorioUsuarios(conexion)
        repo.bloquear_arranque()
        repo.permitir_cuenta_protegida()
        resultado = _asegurar_protegida(repo, nombre, password)
        conexion.commit()
        return resultado
    except Exception:
        conexion.rollback()
        raise
    finally:
        conexion.close()


def _asegurar_protegida(repo: RepositorioUsuarios, nombre: str, password: str) -> str:
    """Pasos de `asegurar_admin_protegido` ya dentro de la transacción."""

    anterior = repo.protegida()
    cambio_de_nombre = anterior is not None and anterior.usuario.casefold() != nombre.casefold()
    if anterior is not None and cambio_de_nombre:
        repo.actualizar(anterior.usuario, {"protegido": False, "activo": False})
        logger.warning("admin_protegido_anterior_desactivada", extra={"usuario": anterior.usuario})

    actual = repo.por_nombre(nombre)
    if actual is None:
        repo.crear(
            usuario=nombre,
            password_hash=hash_password(password),
            token=secrets.token_urlsafe(32),
            rol="admin",
            protegido=True,
        )
        logger.warning("admin_protegido_creado", extra={"usuario": nombre})
        return "creada"

    if not actual.protegido:
        repo.actualizar(
            actual.usuario,
            {
                "rol": "admin",
                "activo": True,
                "protegido": True,
                "password_hash": hash_password(password),
                "token": secrets.token_urlsafe(32),
            },
        )
        logger.warning(
            "admin_protegido_cuenta_existente_adoptada",
            extra={"usuario": actual.usuario, "token_rotado": True, "password_reemplazada": True},
        )
        return "adoptada"

    cambios: dict[str, object] = {}
    if actual.rol != "admin":
        cambios["rol"] = "admin"
    if not actual.activo:
        cambios["activo"] = True
    almacenado = repo.hash_de(actual.usuario)
    if almacenado is None or not verificar_password(password, almacenado):
        cambios["password_hash"] = hash_password(password)
    if not cambios:
        return "sin_cambios"
    repo.actualizar(actual.usuario, cambios)
    logger.warning(
        "admin_protegido_reparado",
        extra={"usuario": actual.usuario, "campos": sorted(cambios)},
    )
    return "reparada"


def usuario_por_token(settings: Settings, token: str) -> UsuarioGuardado | None:
    """Busca el token en la tabla `usuario` abriendo una conexión por petición."""

    if not settings.database_url:
        return None
    conexion = conectar(settings.database_url)
    try:
        return ServicioUsuarios(conexion).por_token(token)
    finally:
        conexion.close()


#: Permite inyectar un doble en las pruebas.
FabricaConexion = Callable[[str], Conexion]
