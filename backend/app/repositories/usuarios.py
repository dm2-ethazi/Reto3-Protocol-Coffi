"""Acceso a la tabla `usuario` (migración 013): cuentas de la app de escritorio.

El repositorio no cifra ni valida reglas de negocio: guarda y devuelve filas. El servicio
`app.services.usuarios` calcula el hash PBKDF2, genera el token y decide los permisos.
"""

from __future__ import annotations

from collections.abc import Mapping
from datetime import datetime, timedelta
from typing import Any, Final

import psycopg

from app.core.errors import DBIntegrityError, UserAlreadyExistsError, UserProtectedError
from app.models.auth import UsuarioGuardado
from app.repositories.conexion import Conexion, Parametros

_COLUMNAS: Final[str] = "usuario, rol, activo, creado_en, actualizado_en, protegido"

_POR_NOMBRE: Final[str] = (
    f"SELECT {_COLUMNAS} FROM usuario WHERE usuario_normalizado = lower(%s::text)"
)
_POR_TOKEN: Final[str] = f"""SELECT {_COLUMNAS} FROM usuario WHERE activo AND id = (
 SELECT usuario_id FROM sesion WHERE token_hash = %s AND caduca_en > statement_timestamp())"""
_LISTAR: Final[str] = f"SELECT {_COLUMNAS} FROM usuario ORDER BY usuario_normalizado"
_INSERTAR: Final[str] = (
    " INSERT INTO usuario (usuario, usuario_normalizado, password_hash, rol, protegido)"
    " VALUES (%(usuario)s::varchar, lower(%(usuario)s::text), %(password_hash)s,"
    " %(rol)s, %(protegido)s)"
    f" RETURNING {_COLUMNAS}"
)
_CONTAR: Final[str] = "SELECT count(*) AS total FROM usuario"
_CONTAR_ADMINS: Final[str] = "SELECT count(*) AS total FROM usuario WHERE rol = 'admin' AND activo"
_PROTEGIDA: Final[str] = f"SELECT {_COLUMNAS} FROM usuario WHERE protegido"
#: Un solo número de cerrojo para todo lo que el arranque escribe en `usuario`.
_CERROJO_ARRANQUE: Final[int] = 7_015_001
_BORRAR: Final[str] = (
    "DELETE FROM usuario WHERE usuario_normalizado = lower(%s::text) RETURNING usuario"
)


def _usuario(fila: Mapping[str, Any]) -> UsuarioGuardado:
    """Fila de `usuario` → modelo; nunca expone el hash de la contraseña."""

    return UsuarioGuardado(
        usuario=str(fila["usuario"]),
        rol=str(fila["rol"]),
        activo=bool(fila["activo"]),
        creado_en=fila["creado_en"],
        actualizado_en=fila["actualizado_en"],
        protegido=bool(fila.get("protegido", False)),
    )


class RepositorioUsuarios:
    """SQL explícito sobre `usuario`; la conexión la comparte con la ruta."""

    def __init__(self, conexion: Conexion) -> None:
        """Recibe la conexión de la petición o del comando de consola."""

        self._conexion = conexion

    def _fila(self, consulta: str, parametros: Parametros = None) -> Mapping[str, Any] | None:
        """Ejecuta la consulta, devuelve su primera fila y traduce los errores de la base."""
        cursor = self._conexion.cursor()
        try:
            cursor.execute(consulta, parametros)
            resultado = cursor.fetchone()
        except psycopg.errors.InsufficientPrivilege as exc:
            raise UserProtectedError() from exc
        except psycopg.errors.IntegrityError as exc:
            raise DBIntegrityError() from exc
        finally:
            cursor.close()
        return resultado if isinstance(resultado, Mapping) else None

    def _filas(self, consulta: str, parametros: Parametros = None) -> list[Mapping[str, Any]]:
        """Ejecuta la consulta, devuelve todas sus filas y traduce los errores de la base."""
        cursor = self._conexion.cursor()
        try:
            cursor.execute(consulta, parametros)
            resultado = cursor.fetchall()
        except psycopg.errors.IntegrityError as exc:
            raise DBIntegrityError() from exc
        finally:
            cursor.close()
        return (
            [fila for fila in resultado if isinstance(fila, Mapping)]
            if isinstance(resultado, list)
            else []
        )

    def por_nombre(self, usuario: str) -> UsuarioGuardado | None:
        """Usuario (y su hash en otra consulta) por nombre, sin distinguir mayúsculas."""

        fila = self._fila(_POR_NOMBRE, [usuario])
        return None if fila is None else _usuario(fila)

    def hash_de(self, usuario: str) -> str | None:
        """Hash PBKDF2 guardado del usuario, o None si no existe."""

        fila = self._fila(
            "SELECT password_hash FROM usuario WHERE usuario_normalizado = lower(%s::text)",
            [usuario],
        )
        return None if fila is None else str(fila["password_hash"])

    def protegida(self) -> UsuarioGuardado | None:
        """La cuenta de administrador protegida, si existe."""

        fila = self._fila(_PROTEGIDA)
        return None if fila is None else _usuario(fila)

    def bloquear_arranque(self) -> None:
        """Toma el cerrojo consultivo de la transacción: los arranques simultáneos se turnan."""

        self._fila("SELECT pg_advisory_xact_lock(%s)", [_CERROJO_ARRANQUE])

    def permitir_cuenta_protegida(self) -> None:
        """Activa, solo en esta transacción, el ajuste que deja tocar la cuenta protegida."""

        self._fila("SELECT set_config('anuario.admin_protegido', 'on', true)")

    def guardar_sesion(
        self, usuario: str, almacenado: str, huella: str, duracion: timedelta
    ) -> datetime | None:
        """Bloquea y vuelve a comprobar la cuenta por si cambió durante PBKDF2."""
        fila = self._fila(
            """INSERT INTO sesion (usuario_id,token_hash,caduca_en)
            SELECT id,%s,statement_timestamp()+%s FROM usuario
            WHERE usuario_normalizado=lower(%s::text) AND activo AND password_hash=%s
            FOR UPDATE RETURNING caduca_en""",
            [huella, duracion, usuario, almacenado],
        )
        return None if fila is None else fila["caduca_en"]

    def purgar(self) -> None:
        """Elimina sesiones caducadas sin materializar las filas."""
        self._fila("WITH bajas AS (DELETE FROM sesion WHERE caduca_en <= now()) SELECT 1")

    def cerrar(self, huella: str) -> None:
        """Elimina solo la sesión presentada."""
        self._fila("DELETE FROM sesion WHERE token_hash=%s RETURNING 1", [huella])

    def revocar(self, usuario: str) -> bool:
        """Revoca todas las sesiones y devuelve si existe la cuenta."""
        return (
            self._fila(
                """WITH cuenta AS (
            SELECT id FROM usuario WHERE usuario_normalizado=lower(%s::text) FOR UPDATE
        ), bajas AS (DELETE FROM sesion USING cuenta WHERE usuario_id=cuenta.id)
        SELECT id FROM cuenta""",
                [usuario],
            )
            is not None
        )

    def por_token(self, token: str) -> UsuarioGuardado | None:
        """Cuenta dueña de una sesión vigente, o None si no existe."""

        fila = self._fila(_POR_TOKEN, [token])
        return None if fila is None else _usuario(fila)

    def listar(self) -> list[UsuarioGuardado]:
        """Todas las cuentas, ordenadas por nombre."""

        return [_usuario(fila) for fila in self._filas(_LISTAR)]

    def contar(self) -> int:
        """Cuántas cuentas hay en la tabla."""

        fila = self._fila(_CONTAR)
        return 0 if fila is None else int(fila["total"])

    def contar_admins_activos(self) -> int:
        """Cuántos administradores activos quedan."""

        fila = self._fila(_CONTAR_ADMINS)
        return 0 if fila is None else int(fila["total"])

    def crear(
        self,
        *,
        usuario: str,
        password_hash: str,
        rol: str,
        creado_en: datetime | None = None,
        protegido: bool = False,
    ) -> UsuarioGuardado:
        """Inserta la cuenta o 409 USER_ALREADY_EXISTS si el nombre está repetido."""

        cursor = self._conexion.cursor()
        try:
            cursor.execute(
                _INSERTAR,
                {
                    "usuario": usuario,
                    "password_hash": password_hash,
                    "rol": rol,
                    "protegido": protegido,
                },
            )
            fila = cursor.fetchone()
        except psycopg.errors.UniqueViolation as exc:
            raise UserAlreadyExistsError(f"El usuario «{usuario}» ya existe") from exc
        except psycopg.errors.InsufficientPrivilege as exc:
            raise UserProtectedError() from exc
        except psycopg.errors.IntegrityError as exc:
            raise DBIntegrityError() from exc
        finally:
            cursor.close()
        if not isinstance(fila, Mapping):
            raise DBIntegrityError()
        return _usuario(fila)

    def actualizar(self, usuario: str, cambios: dict[str, Any]) -> UsuarioGuardado | None:
        """Actualiza columnas permitidas y devuelve la fila nueva (o None si no existe)."""

        if not cambios:
            return self.por_nombre(usuario)
        if cambios.keys() - {"password_hash", "rol", "activo", "protegido"}:
            raise ValueError("Columna de usuario no permitida")
        asignaciones = ", ".join(f"{columna} = %({columna})s" for columna in cambios)
        parametros = {**cambios, "usuario": usuario}
        consulta = (
            f"UPDATE usuario SET {asignaciones}, actualizado_en = now()"
            " WHERE usuario_normalizado = lower(%(usuario)s::text)"
            f" RETURNING {_COLUMNAS}"
        )
        fila = self._fila(consulta, parametros)
        return None if fila is None else _usuario(fila)

    def borrar(self, usuario: str) -> str | None:
        """Borra la cuenta y devuelve su nombre, o None si no existía."""

        fila = self._fila(_BORRAR, [usuario])
        return None if fila is None else str(fila["usuario"])
