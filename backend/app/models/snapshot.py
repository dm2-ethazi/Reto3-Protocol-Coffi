"""Modelos de los snapshots ANR1 v2: petición, aceptación, resúmenes y estado (§4.5)."""

from datetime import datetime
from typing import Literal

from pydantic import BaseModel, Field

ModoSnapshot = Literal["export", "verify", "restore"]
SituacionSnapshot = Literal["en_curso", "ok", "error"]
PATRON_SNAPSHOT_ID = r"^\d{8}T\d{6}Z-[0-9a-f]{6}$"


class SnapshotPeticion(BaseModel):
    """Cuerpo de POST /snapshots."""

    modo: ModoSnapshot = Field(description="Exportar, verificar o restaurar ANR1 v2")
    incluir_medios: bool = Field(
        default=True,
        description="Solo export: false equivale a --without-media",
    )
    snapshot_id: str | None = Field(
        default=None,
        pattern=PATRON_SNAPSHOT_ID,
        description="Verify o restore: identificador de una copia existente",
    )


class SnapshotAceptado(BaseModel):
    """Respuesta 202 de POST /snapshots."""

    snapshot_id: str
    modo: ModoSnapshot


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
    modo: ModoSnapshot
    estado: SituacionSnapshot
    cliente: str | None = None
    iniciado_en: datetime
    terminado_en: datetime | None = None
    resumen: ResumenSnapshot | ResumenRestauracion | None = None
    error: str | None = None


class ItemSnapshot(BaseModel):
    """Metadatos de una exportación o de un fichero publicado."""

    snapshot_id: str
    creado_en: datetime
    bytes: int | None = None
    estado: SituacionSnapshot
    entradas: int | None = None
    incluye_medios: bool | None = None
    sha256_conjunto: str | None = None
    error: str | None = None


class ListadoSnapshots(BaseModel):
    """Exportaciones ordenadas por fecha descendente."""

    items: list[ItemSnapshot]
