"""CLI para verificar una copia ANR1 y cargarla en una instalación vacía."""

import argparse
import sys
from pathlib import Path

import psycopg

from app.core.config import get_settings
from app.core.errors import AnuarioError
from app.services.cargar_snapshot import cargar_snapshot
from app.services.snapshots import PATRON_ID, crear_servicio_anr1


def main() -> int:
    """Verifica la copia solicitada y solo aplica cambios con la opción explícita."""
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("snapshot", metavar="id|fichero")
    parser.add_argument("--aplicar", action="store_true")
    args = parser.parse_args()
    settings = get_settings()
    try:
        ruta = (
            crear_servicio_anr1(settings).existente(args.snapshot)
            if PATRON_ID.fullmatch(args.snapshot)
            else Path(args.snapshot)
        )
        resumen = cargar_snapshot(settings, ruta, aplicar=args.aplicar)
    except AnuarioError as exc:
        print(f"{exc.code.value}: {exc}", file=sys.stderr)
        return 1
    except (OSError, ValueError, psycopg.Error) as exc:
        print(f"Error de carga: {type(exc).__name__}", file=sys.stderr)
        return 1
    print(resumen.model_dump_json(indent=2))
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
