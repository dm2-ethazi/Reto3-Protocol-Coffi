"""Informe de la importación de PotterDB (contrato §4.2 y §3, issue #8).

`POST /imports` solo devuelve el `import_id`; el estado y los contadores se consultan
en `GET /imports/{id}`, que lee la fila de la tabla `importacion`.
"""

from datetime import datetime
from typing import Final
from uuid import UUID

from pydantic import BaseModel, Field

from app.models.documento import FichaNarrativa
from app.models.personaje import FichaFuente

#: Estados de una importación: en curso mientras corre, ok si termina y error si falla.
ESTADOS_IMPORTACION: Final[tuple[str, ...]] = ("en_curso", "ok", "error")


class ConservadosPorAlmacen(BaseModel):
    """Valores conservados por edición en cada almacén dueño de la marca (§4.2.2)."""

    relational: int = Field(default=0, ge=0)
    xml: int = Field(default=0, ge=0)


class InformeImportacion(BaseModel):
    """Fila de `importacion` traducida al informe de §4.2 (`fecha`, `páginas`, altas…)."""

    import_id: UUID
    estado: str
    iniciada_en: datetime
    terminada_en: datetime | None = None
    paginas: int = Field(default=0, ge=0)
    altas: int = Field(default=0, ge=0)
    actualizaciones: int = Field(default=0, ge=0)
    conservados_por_edicion: int = Field(default=0, ge=0)
    conservados_por_almacen: ConservadosPorAlmacen = Field(default_factory=ConservadosPorAlmacen)
    descartes: int = Field(default=0, ge=0)
    lapidas: int = Field(default=0, ge=0)
    duracion_ms: int | None = Field(default=None, ge=0)
    error: str | None = Field(
        default=None,
        description="Código estable del fallo (POTTERDB_UNAVAILABLE, INTERRUPTED…)",
    )


class PaginaImportaciones(BaseModel):
    """Listado paginado de `GET /imports`, de la más reciente a la más antigua."""

    items: list[InformeImportacion]
    page: int
    size: int
    total: int


class ImportacionIniciada(BaseModel):
    """Cuerpo del 202 de `POST /imports`: el id con el que se consulta el estado."""

    import_id: UUID


class LoteImportacion(BaseModel):
    """Páginas descargadas y fichas normalizadas, antes de tocar PostgreSQL."""

    paginas: int = Field(default=0, ge=0)
    paginas_sin_cambios: int = Field(default=0, ge=0)
    descartes: int = Field(default=0, ge=0)
    fichas: list[FichaFuente] = Field(default_factory=list)
    narrativas: dict[str, FichaNarrativa] = Field(
        default_factory=dict,
        description="Campos documentales de cada recurso, por potterdb_id (#12)",
    )
    consolidados: list[tuple[str, str]] = Field(
        default_factory=list,
        description="(slug local, potterdb_id) de las filas vivas tras el upsert",
    )
