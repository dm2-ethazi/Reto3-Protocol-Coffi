from collections.abc import Sequence
from typing import Protocol

from app.core.errors import CharacterNotFoundError
from app.models.trace import LayerTrace
from app.repositories.probes import UnavailableProbe


class LayerProbe(Protocol):
    """Consulta una capa concreta por slug."""

    capa: str

    def consultar(self, slug: str) -> LayerTrace:
        """Devuelve presencia, checksum y tamaño en esa capa."""
        ...


class TraceService:
    """Orquesta las tres capas con almacenamiento propio."""

    def __init__(self, probes: Sequence[LayerProbe]) -> None:
        self._probes = tuple(probes)

    def trace(self, slug: str) -> list[LayerTrace]:
        """Devuelve la traza o falla si el personaje no está en ninguna capa."""

        traces = [probe.consultar(slug) for probe in self._probes]
        if not any(trace.presente for trace in traces):
            raise CharacterNotFoundError(f"No existe el personaje '{slug}'")
        return traces


def default_trace_service() -> TraceService:
    """Hasta #2/#6/#12/#14 las tres capas están sin configurar."""

    return TraceService(
        [
            UnavailableProbe("postgresql"),
            UnavailableProbe("basex"),
            UnavailableProbe("anr1"),
        ]
    )
