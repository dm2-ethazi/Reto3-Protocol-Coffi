"""Cuentas, sesiones temporales y mantenimiento del administrador protegido."""

from __future__ import annotations

import hashlib
import logging
import secrets
from collections.abc import Callable
from datetime import timedelta

from app.core.config import Settings
from app.core.errors import UserNotFoundError, UserProtectedError, ValidationFailedError
from app.core.security import Scope, hash_password, verificar_password
from app.models.auth import (
    TokenEmitido,
    UsuarioCambio,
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

ADMIN_INICIAL = "admin"
_CLAVE_RETIRADA = "admln"
_SENUELO = hash_password(secrets.token_urlsafe(32))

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
    """Proyecta los campos públicos de la cuenta."""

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

    def iniciar_sesion(
        self, usuario: str, password: str, duracion: timedelta = timedelta(hours=12)
    ) -> TokenEmitido | None:
        """Verifica una vez incluso sin cuenta y registra únicamente la huella."""
        almacenado = self._repo.hash_de(usuario) if "\x00" not in usuario else None
        valida = verificar_password(password, almacenado or _SENUELO)
        if not valida or not almacenado or password == _CLAVE_RETIRADA:
            return None
        token = secrets.token_urlsafe(32)
        caduca = self._repo.guardar_sesion(
            usuario, almacenado, hashlib.sha256(token.encode()).hexdigest(), duracion
        )
        if caduca is None:
            return None
        cuenta = self._repo.por_nombre(usuario)
        if cuenta is None:
            return None
        self._repo.purgar()
        return TokenEmitido(
            token=token,
            cliente=cuenta.usuario,
            rol=cuenta.rol,
            scopes=scopes_de_rol(cuenta.rol),
            caduca_en=caduca,
        )

    def cerrar(self, huella: str) -> None:
        """Cierra la sesión de la petición."""
        self._repo.cerrar(huella)

    def revocar(self, usuario: str) -> None:
        """Cierra todas las sesiones de la cuenta."""
        if not self._repo.revocar(usuario):
            raise UserNotFoundError("No existe la cuenta")

    def por_token(self, token: str) -> UsuarioGuardado | None:
        """Cuenta activa dueña del token, o None."""

        guardado = self._repo.por_token(hashlib.sha256(token.encode()).hexdigest())
        if guardado is None or not guardado.activo:
            return None
        return guardado

    def listar(self) -> list[UsuarioPublico]:
        """Todas las cuentas sin token ni contraseña."""

        return [publico(guardado) for guardado in self._repo.listar()]

    def crear(self, datos: UsuarioNuevo) -> UsuarioPublico:
        """Alta con contraseña PBKDF2."""

        password = datos.password.get_secret_value()
        if len(password) < MIN_PASSWORD:
            raise ValidationFailedError(
                f"la contraseña debe tener al menos {MIN_PASSWORD} caracteres"
            )
        guardado = self._repo.crear(
            usuario=datos.usuario,
            password_hash=hash_password(password),
            rol=datos.rol,
        )
        return publico(guardado)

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
    """Crea `admin` con la clave configurada si la tabla está vacía; devuelve si lo ha creado."""

    if not settings.database_url:
        return False
    conexion = conectar(settings.database_url)
    try:
        repo = RepositorioUsuarios(conexion)
        repo.bloquear_arranque()
        repo.purgar()
        if repo.contar() > 0:
            hash_admin = repo.hash_de(ADMIN_INICIAL)
            if hash_admin and verificar_password(_CLAVE_RETIRADA, hash_admin):
                logger.warning(
                    "Clave inicial retirada. Ejecuta python -m app.cli.usuarios --cambiar admin"
                )
            conexion.commit()
            return False
        if not settings.admin_inicial_password:
            if not settings.admin_protegido_password:
                logger.warning("Configura ADMIN_INICIAL_PASSWORD (mínimo 12 caracteres) y reinicia")
            return False
        repo.crear(
            usuario=ADMIN_INICIAL,
            password_hash=hash_password(settings.admin_inicial_password.get_secret_value()),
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
    contraseña del `.env` y se revocan sus sesiones). Si el nombre del `.env` cambia, la anterior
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
            },
        )
        logger.warning(
            "admin_protegido_cuenta_existente_adoptada",
            extra={"usuario": actual.usuario, "password_reemplazada": True},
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
    """Busca la cuenta de una sesión vigente en una conexión por petición."""

    if not settings.database_url:
        return None
    conexion = conectar(settings.database_url)
    try:
        return ServicioUsuarios(conexion).por_token(token)
    finally:
        conexion.close()


#: Permite inyectar un doble en las pruebas.
FabricaConexion = Callable[[str], Conexion]
