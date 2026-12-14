"""Genera una entrada de `API_USERS` sin dejar la contraseña en el historial.

Uso:

    uv run python -m app.cli.usuarios --usuario jairo

Pide la contraseña dos veces por `getpass` e imprime el JSON que se pega en `.env`.
No escribe ningún fichero.
"""

import argparse
import getpass
import json
import secrets

from app.core.security import hash_password


def main() -> int:
    """Pide la contraseña y escribe la entrada JSON en la salida estándar."""

    parser = argparse.ArgumentParser(description="Genera una entrada de API_USERS")
    parser.add_argument("--usuario", required=True, help="Nombre de usuario")
    parser.add_argument("--token", default="", help="Token fijo; si falta, se genera uno")
    parser.add_argument(
        "--scopes",
        nargs="+",
        default=["read", "write", "admin"],
        choices=["read", "write", "admin"],
        help="Permisos del usuario",
    )
    parser.add_argument(
        "--iteraciones",
        type=int,
        default=600_000,
        help="Iteraciones de PBKDF2-SHA256",
    )
    args = parser.parse_args()

    password = getpass.getpass("Contraseña: ")
    if not password:
        print("La contraseña no puede estar vacía")
        return 1
    if password != getpass.getpass("Repite la contraseña: "):
        print("Las contraseñas no coinciden")
        return 1

    token = args.token or secrets.token_urlsafe(32)
    entrada = {
        args.usuario: {
            "password_hash": hash_password(password, iterations=args.iteraciones),
            "token": token,
            "scopes": args.scopes,
        }
    }
    print(json.dumps(entrada, ensure_ascii=False))
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
