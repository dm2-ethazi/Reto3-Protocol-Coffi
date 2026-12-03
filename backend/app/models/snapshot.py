"""Modelos de los snapshots ANR1 v2: petición, aceptación, resúmenes y estado (§4.5)."""

from datetime import datetime
from typing import Literal

from pydantic import BaseModel, Field


class SnapshotPeticion(BaseModel):
    """Cuerpo de POST /snapshots."""

    modo: Literal["export", "restore"] = Field(description="Exportar o restaurar ANR1 v2")
    incluir_medios: bool = Field(
        default=True,
        description="Solo export: false equivale a --without-media",
    )
    snapshot_id: str | None = Field(
        default=None,
        pattern=r"^\d{8}T\d{6}Z-[0-9a-f]{6}$",
        description="Solo restore: snapshot que se extrae en data/restored",
    )


class SnapshotAceptado(BaseModel):
    """Respuesta 202 de POST /snapshots."""

    snapshot_id: str
    modo: Literal["export", "restore"]


class ResumenSnapshot(BaseModel):
    """Lo que contiene un snapshot ya publicado."""

    snapshot_id: str
    entradas: int
    por_tipo: dict[str, int]
    bytes: int
    incluye_medios: bool
    sha256_conjunto: str


class ResumenRestauracion(BaseModel):
    """Resultado de extraer un snapshot en data/restored/<id>."""

    snapshot_id: str
    directorio: str
    entradas: int
    tablas: list[str]


class EstadoSnapshot(BaseModel):
    """Estado persistido junto al snapshot para auditar quién lanzó qué y cuándo."""

    snapshot_id: str
    modo: Literal["export", "restore"]
    estado: Literal["en_curso", "ok", "error"]
    cliente: str | None = None
    iniciado_en: datetime
    terminado_en: datetime | None = None
    resumen: ResumenSnapshot | ResumenRestauracion | None = None
    error: str | None = None
