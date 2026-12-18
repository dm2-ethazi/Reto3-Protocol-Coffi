"""Mantenimiento de la persistencia desde la consola (contrato §4.6, #15).

    uv run python -m app.cli.persistencia --verify
    uv run python -m app.cli.persistencia --reconcile
    uv run python -m app.cli.persistencia --rebuild

Ejecuta el mismo código que POST /persistence/run, deja el estado en
data/persistence/<run_id>.json e imprime el informe en JSON. Sale con 0 si no queda
ninguna incidencia, 1 si queda alguna y 2 si la ejecución falla.
"""

import argparse
import sys
from collections.abc import Sequence
from datetime import UTC, datetime

from app.core.config import get_settings
from app.models.persistencia import EstadoRun, ModoPersistencia
from app.repositories.basex import crear_repositorio_basex
from app.services.persistencia import ServicioPersistencia, crear_servicio_persistencia
from app.services.snapshots import crear_servicio_anr1, nuevo_id
from app.services.xml import FuenteBaseX


def crear_servicio() -> ServicioPersistencia:  # pragma: no cover - configuración real
    """Arma el servicio con la configuración real: BaseX y el último snapshot disponible."""

    settings = get_settings()
    basex = crear_repositorio_basex(settings)
    anr1 = crear_servicio_anr1(settings, [FuenteBaseX(basex)] if basex is not None else [])
    return crear_servicio_persistencia(settings, basex, anr1)


def main(argv: Sequence[str] | None = None, servicio: ServicioPersistencia | None = None) -> int:
    """Ejecuta el modo pedido y devuelve 0 sin incidencias, 1 con ellas y 2 si falla."""

    parser = argparse.ArgumentParser(description=__doc__.splitlines()[0] if __doc__ else None)
    grupo = parser.add_mutually_exclusive_group(required=True)
    grupo.add_argument("--verify", action="store_const", const="verify", dest="modo")
    grupo.add_argument("--reconcile", action="store_const", const="reconcile", dest="modo")
    grupo.add_argument("--rebuild", action="store_const", const="rebuild", dest="modo")
    args = parser.parse_args(argv)
    modo: ModoPersistencia = args.modo

    servicio = servicio or crear_servicio()
    estado = servicio.lanzar(
        EstadoRun(
            run_id=nuevo_id(),
            modo=modo,
            estado="en_curso",
            cliente="cli",
            iniciado_en=datetime.now(UTC),
        )
    )
    print(estado.model_dump_json(indent=2))
    if estado.estado == "error" or estado.informe is None:
        print(f"{modo} ha fallado: {estado.error}", file=sys.stderr)
        return 2
    return 1 if estado.informe.incidencias else 0


if __name__ == "__main__":  # pragma: no cover
    raise SystemExit(main())
