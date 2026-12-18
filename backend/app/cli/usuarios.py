"""Lista cuentas, las crea o cambia su contraseña sin mostrarla."""

import argparse
import getpass
import warnings
from collections.abc import Sequence

from app.core.config import get_settings
from app.models.auth import UsuarioCambio, UsuarioNuevo
from app.repositories.conexion import conectar
from app.services.usuarios import MIN_PASSWORD, ServicioUsuarios


def main(argv: Sequence[str] | None = None) -> int:
    """Lista, crea o modifica cuentas; 2 si falta la base o los datos."""

    parser = argparse.ArgumentParser(description=__doc__.splitlines()[0])
    grupo = parser.add_mutually_exclusive_group(required=True)
    grupo.add_argument("--listar", action="store_true", help="Muestra los usuarios y su rol")
    grupo.add_argument("--crear", metavar="USUARIO", help="Crea un usuario nuevo")
    parser.add_argument("--rol", choices=["admin", "basico"], default="basico")
    grupo.add_argument(
        "--cambiar", metavar="USUARIO", help="Cambia la contraseña y revoca las sesiones"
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

        with warnings.catch_warnings():
            warnings.simplefilter("error", getpass.GetPassWarning)
            password = getpass.getpass("Contraseña: ")
            if password != getpass.getpass("Repite la contraseña: "):
                print("Las contraseñas no coinciden")
                return 1
        if len(password) < MIN_PASSWORD:
            print(f"La contraseña debe tener al menos {MIN_PASSWORD} caracteres")
            return 1
        if args.cambiar:
            servicio.actualizar(args.cambiar, UsuarioCambio(password=password))
            mensaje = "Contraseña actualizada"
        else:
            creado = servicio.crear(
                UsuarioNuevo(usuario=args.crear, password=password, rol=args.rol)
            )
            mensaje = f"Usuario creado: {creado.usuario} ({creado.rol})"
        conexion.commit()
        print(mensaje)
        return 0
    except Exception:  # noqa: BLE001 - mensaje corto en consola
        conexion.rollback()
        print("No se pudo completar la operación. Comprueba la cuenta y la terminal.")
        return 1
    finally:
        conexion.close()


if __name__ == "__main__":  # pragma: no cover - entrada de consola
    raise SystemExit(main())
