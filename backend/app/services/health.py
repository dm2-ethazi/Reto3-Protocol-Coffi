from app.core.config import Settings
from app.models.health import HealthResponse, LayerHealth

LAYERS = ("json", "csv", "xml", "binary", "relational")


def build_health(settings: Settings) -> HealthResponse:
    """Devuelve el estado real: en #1 las capas aún no están configuradas."""

    capas = {
        name: LayerHealth(estado="not_configured", detalle="Pendiente de su issue de capa")
        for name in LAYERS
    }
    return HealthResponse(
        estado="degraded",
        version=settings.app_version,
        capas=capas,
    )
