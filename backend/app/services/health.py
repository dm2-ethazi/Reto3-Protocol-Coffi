"""Estado real de las capas construidas en esta rama (contrato §4.1, issue #1).

PostgreSQL es la única capa ya integrada: /health comprueba con una consulta que
responde y que la tabla `personaje` —de la que se calcula el CSV— es consultable. Las
capa XML comprueba BaseX con una consulta real si está configurado (#12). La binaria se
informa como `not_configured` hasta que exista su capa, y el JSON de evidencia llega con
el importador (#8). Ninguna capa
se informa como `ok` sin comprobarla, y un fallo deja la capa en `down` sin tumbar
/health.
"""

import logging
import os
import shutil
from collections.abc import Callable

import psycopg
from psycopg.rows import dict_row

from app.core.config import Settings
from app.models.health import HealthResponse, LayerHealth

logger = logging.getLogger("anuario.health")

LAYERS = ("json", "csv", "xml", "binary", "relational")

_RELACIONAL = "SELECT 1"
# El CSV se calcula en cada petición desde `personaje`: si la tabla no responde, no hay proyección.
_CSV = "SELECT 1 FROM personaje LIMIT 1"
_PENDIENTE = "Pendiente de su issue de capa (#8/#12/#14)"


def _seguro(nombre: str, comprobar: Callable[[], LayerHealth]) -> LayerHealth:
    """Una comprobación nunca tumba /health: si falla, la capa queda en `down`."""

    try:
        return comprobar()
    except Exception:
        logger.exception("health_comprobacion_fallida", extra={"capa": nombre})
        return LayerHealth(estado="down", detalle="La comprobación ha fallado")


def _postgres(settings: Settings, consulta: str, capa: str) -> LayerHealth:
    """Comprueba PostgreSQL con una consulta real y un tiempo de conexión acotado."""

    if not settings.database_url:
        return LayerHealth(estado="not_configured", detalle="DATABASE_URL no está configurada")
    try:
        with psycopg.connect(
            settings.database_url,
            row_factory=dict_row,
            connect_timeout=settings.db_timeout_s,
        ) as conexion:
            conexion.execute(consulta).fetchone()
    except (psycopg.Error, OSError) as exc:
        logger.warning("health_postgres", extra={"capa": capa, "error": type(exc).__name__})
        return LayerHealth(estado="down", detalle="PostgreSQL no responde")
    return LayerHealth(estado="ok")


def _json(settings: Settings) -> LayerHealth:
    """Evidencia cruda de PotterDB (#8): sin páginas guardadas no hay capa JSON."""

    if not settings.potterdb_dir.is_dir() or not any(settings.potterdb_dir.glob("*.json")):
        return LayerHealth(
            estado="not_configured", detalle="Sin evidencia de PotterDB importada"
        )
    return LayerHealth(estado="ok")


def _binaria(settings: Settings) -> LayerHealth:
    """Capa de medios (#14): ffmpeg/ffprobe instalados y data/media escribible."""

    if shutil.which(settings.ffprobe_bin) is None or shutil.which(settings.ffmpeg_bin) is None:
        return LayerHealth(
            estado="not_configured", detalle="ffmpeg/ffprobe no están instalados"
        )
    try:
        settings.media_dir.mkdir(parents=True, exist_ok=True)
        sonda = settings.media_dir / f".health-{os.getpid()}"
        sonda.write_bytes(b"ok")
        sonda.unlink()
    except OSError:
        return LayerHealth(estado="down", detalle="data/media no se puede escribir")
    return LayerHealth(estado="ok")


def _basex(disponible: Callable[[], bool] | None) -> LayerHealth:
    """BaseX (#12): una consulta trivial por REST con las credenciales de la API."""

    if disponible is None:
        return LayerHealth(estado="not_configured", detalle="BASEX_PASSWORD no está configurada")
    if not disponible():
        return LayerHealth(estado="down", detalle="BaseX no responde")
    return LayerHealth(estado="ok")


def build_health(
    settings: Settings, xml_disponible: Callable[[], bool] | None = None
) -> HealthResponse:
    """Devuelve el estado comprobado de cada capa, sin inventar `ok`."""

    comprobaciones: dict[str, Callable[[], LayerHealth]] = {
        "json": lambda: _json(settings),
        "csv": lambda: _postgres(settings, _CSV, "csv"),
        "xml": lambda: _basex(xml_disponible),
        "binary": lambda: _binaria(settings),
        "relational": lambda: _postgres(settings, _RELACIONAL, "relational"),
    }
    capas = {nombre: _seguro(nombre, comprobaciones[nombre]) for nombre in LAYERS}
    estado = "ok" if all(capa.estado == "ok" for capa in capas.values()) else "degraded"
    return HealthResponse(estado=estado, version=settings.app_version, capas=capas)
