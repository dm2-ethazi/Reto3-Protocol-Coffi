"""Gestiona usuarios con contraseña de la API (tabla `usuario`, migración 013).

Uso:

    uv run python -m app.cli.usuarios --listar
    uv run python -m app.cli.usuarios --crear jairo --rol basico

Al crear pide la contraseña dos veces por `getpass`, la guarda con PBKDF2 en la base y
muestra el token fijo del usuario nuevo. El comando no escribe contraseñas en logs ni
en ficheros. La primera cuenta `admin` / `admln` la crea la API al arrancar si no hay
ninguna. La cuenta protegida del `.env` no se crea ni se cambia desde aquí: la mantiene el
arranque de la API.
"""

import argparse
from collections.abc import Sequence

from app.core.config import get_settings
from app.models.auth import UsuarioNuevo
from app.repositories.conexion import conectar
from app.services.usuarios import MIN_PASSWORD, ServicioUsuarios


def main(argv: Sequence[str] | None = None) -> int:
    """Lista cuentas o crea una nueva; 2 si falta la base o los datos."""

    parser = argparse.ArgumentParser(description=__doc__.splitlines()[0])
    grupo = parser.add_mutually_exclusive_group(required=True)
    grupo.add_argument("--listar", action="store_true", help="Muestra los usuarios y su rol")
    grupo.add_argument("--crear", metavar="USUARIO", help="Crea un usuario nuevo")
    parser.add_argument("--rol", choices=["admin", "basico"], default="basico")
    parser.add_argument(
        "--password",
        default=None,
        help="Contraseña (si falta se pide por consola; no recomendado en el historial)",
    )
    args = parser.parse_args(argv)

    settings = get_settings()
    if not settings.database_url:
        print("Falta DATABASE_URL")
        return 2

    conexion = conectar(settings.database_url)
    try:
        servicio = ServicioUsuarios(conexion)
        if args.listar:
            for usuario in servicio.listar():
                estado = "activo" if usuario.activo else "inactivo"
                marca = "\tprotegido" if usuario.protegido else ""
                print(f"{usuario.usuario}\t{usuario.rol}\t{estado}{marca}")
            return 0

        password = args.password
        if password is None:
            import getpass

            password = getpass.getpass("Contraseña: ")
            if password != getpass.getpass("Repite la contraseña: "):
                print("Las contraseñas no coinciden")
                return 1
        if len(password) < MIN_PASSWORD:
            print(f"La contraseña debe tener al menos {MIN_PASSWORD} caracteres")
            return 1
        creado = servicio.crear(UsuarioNuevo(usuario=args.crear, password=password, rol=args.rol))
        conexion.commit()
        print(f"Usuario creado: {creado.usuario} ({creado.rol})")
        print(f"Token fijo: {creado.token}")
        return 0
    except Exception as exc:  # noqa: BLE001 - mensaje corto en consola
        conexion.rollback()
        print(f"No se pudo completar: {exc}")
        return 1
    finally:
        conexion.close()


if __name__ == "__main__":  # pragma: no cover - entrada de consola
    raise SystemExit(main())
