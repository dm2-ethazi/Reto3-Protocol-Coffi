"""Traza de un personaje en PostgreSQL, BaseX y ANR1 (§4.8).

Cada capa se consulta a través de un `LayerProbe`, así la traza funciona igual con el almacén
real que con un doble de pruebas, y una capa sin configurar responde «ausente» en vez de
romper la respuesta entera.
"""

from collections.abc import Sequence
from typing import Protocol

from app.core.errors import CharacterNotFoundError
from app.models.trace import LayerTrace
from app.repositories.probes import FuncionProbe, UnavailableProbe
from app.services.snapshots import ServicioAnr1
from app.services.xml import ServicioXml


class LayerProbe(Protocol):
    """Consulta una capa concreta por slug."""

    capa: str

    def consultar(self, slug: str) -> LayerTrace:
        """Devuelve presencia, checksum y tamaño en esa capa."""
        ...


class TraceService:
    """Orquesta las tres capas con almacenamiento propio."""

    def __init__(self, probes: Sequence[LayerProbe]) -> None:
        """Recibe las sondas en el orden en que quieren presentarse en la respuesta."""
        self._probes = tuple(probes)

    def trace(self, slug: str) -> list[LayerTrace]:
        """Devuelve la traza o falla si el personaje no está en ninguna capa."""

        traces = [probe.consultar(slug) for probe in self._probes]
        if not any(trace.presente for trace in traces):
            raise CharacterNotFoundError(f"No existe el personaje '{slug}'")
        return traces


def default_trace_service(
    *,
    anr1: ServicioAnr1 | None = None,
    basex: ServicioXml | None = None,
    postgres: LayerProbe | None = None,
) -> TraceService:
    """PostgreSQL mira su fila (#1), BaseX su documento (#12) y ANR1 el último
    snapshot (#14). Una capa no configurada responde ausente."""

    sonda_postgres: LayerProbe = postgres or UnavailableProbe("postgresql")
    sonda_basex: LayerProbe = (
        FuncionProbe("basex", basex.traza) if basex is not None else UnavailableProbe("basex")
    )
    sonda_anr1: LayerProbe = (
        FuncionProbe("anr1", anr1.traza) if anr1 is not None else UnavailableProbe("anr1")
    )
    return TraceService([sonda_postgres, sonda_basex, sonda_anr1])
