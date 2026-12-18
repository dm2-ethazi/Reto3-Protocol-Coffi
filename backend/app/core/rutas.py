"""Validación de rutas relativas guardadas en los almacenes."""

from pathlib import Path


def confinada(raiz: Path, referencia: str, *, con_prefijo: bool = False) -> Path | None:
    """Resuelve bajo la carpeta indicada y rechaza enlaces o componentes ambiguos.

    Con prefijo, la referencia incluye el nombre de la carpeta, como media/slug/video.mp4.
    """
    if (
        not isinstance(referencia, str)
        or not referencia
        or any(c in referencia for c in ("\\", ":", "\x00"))
    ):
        return None
    partes = referencia.split("/")
    if any(p in {"", ".", ".."} for p in partes):
        return None
    if con_prefijo:
        if partes[0] != raiz.name or len(partes) < 2:
            return None
        partes = partes[1:]
    try:
        ruta = raiz.parent.resolve() / raiz.name
        destino = ruta.joinpath(*partes)
        if ruta in destino.parents and destino.resolve() == destino:
            return destino
    except (OSError, RuntimeError, ValueError):
        return None
    return None
