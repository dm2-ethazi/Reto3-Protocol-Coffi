"""Modelos de persona, casa y peticiones de /characters (contrato §3 y §4.2.2).

Aquí solo hay datos y validaciones: ni SQL ni HTTP. Los tipos compuestos del modelo
relacional (`varita`, `ubicacion`) se representan como objetos anidados.
"""

from datetime import datetime
from typing import Literal
from uuid import UUID

from pydantic import BaseModel, Field


class Varita(BaseModel):
    """Tipo compuesto TIPO_VARITA: no existe sin su dueño."""

    madera: str | None = None
    nucleo: str | None = None
    longitud_cm: float | None = None


class Ubicacion(BaseModel):
    """Tipo compuesto TIPO_UBICACION: valor del personaje, no entidad con JOIN."""

    latitud: float
    longitud: float
    nombre_lugar: str


class CampoEditado(BaseModel):
    """Una entrada de campos_editados (§4.2.2): qué campo de fuente tocó una persona."""

    campo: str
    autor: str | None = None
    actualizado_en: datetime | None = None


class Personaje(BaseModel):
    """Fila de la tabla personaje, con los tipos compuestos ya descompuestos."""

    id: int
    slug: str
    potterdb_id: str | None
    nombre: str
    nombre_original: str | None
    especie: str | None
    genero: str | None
    casa: str | None
    rol: str | None
    descripcion: str | None
    patronus: str | None
    vivo: bool | None
    alias: list[str]
    varita: Varita | None
    ubicacion: Ubicacion | None
    retrato_ref: str | None
    video_ref: str | None
    video_duracion_s: int | None
    import_id: UUID | None
    actualizado_en: datetime
    row_hash: str
    borrado_en: datetime | None
    campos_editados: list[CampoEditado]


class Casa(BaseModel):
    """Casa con su número de personajes vivos."""

    nombre: str
    personajes: int


class LugarPersonaje(BaseModel):
    """Proyección de Q1: nombre, lugar y latitud redondeada, sin JOIN."""

    nombre: str
    lugar: str
    latitud_redondeada: float | None


class FichaFuente(BaseModel):
    """Personaje de PotterDB ya normalizado por el importador (#8).

    `row_hash` se calcula solo con los campos de fuente, para que repetir la importación
    sin cambios informe 0 actualizaciones.
    """

    potterdb_id: str
    slug: str
    nombre: str
    row_hash: str
    nombre_original: str | None = None
    especie: str | None = None
    genero: str | None = None
    casa: str | None = None
    rol: str | None = None
    descripcion: str | None = None
    patronus: str | None = None
    vivo: bool | None = None
    alias: list[str] = Field(default_factory=list)
    varita: Varita | None = None
    ubicacion: Ubicacion | None = None
    retrato_ref: str | None = None
    video_ref: str | None = None
    video_duracion_s: int | None = None


class PersonajePatch(BaseModel):
    """Campos de fuente que un PATCH puede escribir; cada uno se marca en campos_editados."""

    nombre: str | None = None
    nombre_original: str | None = None
    especie: str | None = None
    genero: str | None = None
    casa: str | None = None
    patronus: str | None = None
    varita: Varita | None = None
    alias: list[str] | None = None


SLUG_PATTERN = r"^[a-z0-9]+(?:-[a-z0-9]+)*$"

OrdenPersonajes = Literal[
    "nombre",
    "-nombre",
    "slug",
    "-slug",
    "actualizado_en",
    "-actualizado_en",
]


class PersonajeNuevo(BaseModel):
    """Alta manual de §4.3 (POST /characters): identidad y campos de fuente.

    No admite `vivo` (se deriva de la muerte del XML) ni `row_hash`, que calcula el
    servidor con estos mismos campos. `ubicacion` y los medios tienen su propia ruta.
    """

    slug: str = Field(min_length=1, max_length=120, pattern=SLUG_PATTERN)
    nombre: str = Field(min_length=1, max_length=200)
    potterdb_id: str | None = Field(default=None, max_length=120)
    nombre_original: str | None = None
    especie: str | None = None
    genero: str | None = None
    casa: str | None = Field(default=None, max_length=20)
    rol: str | None = Field(default=None, max_length=30)
    descripcion: str | None = None
    patronus: str | None = None
    alias: list[str] = Field(default_factory=list)
    varita: Varita | None = None


class PaginaPersonajes(BaseModel):
    """Listado paginado de §3: `{items, page, size, total}`."""

    items: list[Personaje]
    page: int
    size: int
    total: int


class ResultadoUpsert(BaseModel):
    """Informe de una fila importada (§4.2 paso 2 y 3)."""

    accion: Literal["alta", "actualizacion", "sin_cambios", "descartado"]
    id: int | None
    slug: str
    potterdb_id: str | None
    slug_fuente: str
    slug_cambia: bool = Field(
        description="La fuente trae otro slug: se conserva el local y se informa",
    )
    campos_conservados: list[str] = Field(
        default_factory=list,
        description="Campos marcados en campos_editados que la fuente no ha pisado",
    )
