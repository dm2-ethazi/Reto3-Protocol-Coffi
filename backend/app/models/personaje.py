"""Modelos de persona, casa y peticiones de /characters (contrato §3 y §4.2.2).

Aquí solo hay datos y validaciones: ni SQL ni HTTP. Los tipos compuestos del modelo
relacional (`varita`, `ubicacion`) se representan como objetos anidados.
"""

from datetime import datetime
from typing import Annotated, Literal, Self
from uuid import UUID

from pydantic import (
    AliasChoices,
    BaseModel,
    BeforeValidator,
    ConfigDict,
    Field,
    field_validator,
    model_validator,
)

from app.core.limpieza import (
    CASAS,
    MAX_ALIASES,
    MAX_CASA,
    MAX_DESCRIPCION,
    MAX_LUGAR,
    MAX_MADERA,
    MAX_NOMBRE,
    MAX_ROL,
    MAX_SLUG,
    MAX_VARITAS,
    limitar,
    rol_estricto,
)
from app.core.limpieza import (
    lista as limpiar_lista,
)
from app.core.limpieza import (
    nombre as limpiar_nombre,
)
from app.core.limpieza import (
    texto as limpiar_texto,
)

_SLUG_PATTERN = r"^[a-z0-9]+(?:-[a-z0-9]+)*$"


def _texto_antes(valor: object) -> object:
    """Aplica NFC/trim a cualquier cadena que llegue por el cuerpo."""

    return limpiar_texto(valor) if isinstance(valor, str) else valor


def _nombre_antes(valor: object) -> object:
    """Limpia el nombre antes de validarlo."""
    return limpiar_nombre(valor) if isinstance(valor, str) else valor


def _lista_antes(valor: object) -> object:
    """Alias limpios y como mucho tres: la ficha no publica más."""

    return limitar(limpiar_lista(valor), MAX_ALIASES) if isinstance(valor, list) else valor


def _rol_antes(valor: object) -> object:
    """Rol del anuario: solo alumnado o profesorado; cualquier otro valor es 400."""

    return rol_estricto(valor) if isinstance(valor, str) else valor


Texto = Annotated[str, BeforeValidator(_texto_antes)]
Nombre = Annotated[str, BeforeValidator(_nombre_antes)]
Alias = Annotated[list[str], BeforeValidator(_lista_antes)]
Rol = Annotated[str, BeforeValidator(_rol_antes)]


class Varita(BaseModel):
    """Tipo compuesto TIPO_VARITA: no existe sin su dueño.

    Acepta `cm` como nombre heredado de los clientes y `longitud_cm` como nombre de la
    tabla; ambos escriben la misma columna `numeric(4,1)`, así que su rango es el real
    del almacén (0 a 999,9 cm) y no un valor inventado por el modelo.
    """

    model_config = ConfigDict(populate_by_name=True)

    madera: Texto | None = Field(default=None, max_length=MAX_MADERA)
    nucleo: Texto | None = Field(default=None, max_length=MAX_MADERA)
    longitud_cm: float | None = Field(
        default=None,
        ge=0,
        le=999.9,
        validation_alias=AliasChoices("longitud_cm", "cm", "longitud"),
    )


class Ubicacion(BaseModel):
    """Tipo compuesto TIPO_UBICACION: valor del personaje, no entidad con JOIN."""

    latitud: float = Field(ge=-90, le=90)
    longitud: float = Field(ge=-180, le=180)
    nombre_lugar: Texto = Field(min_length=1, max_length=MAX_LUGAR)


class CampoEditado(BaseModel):
    """Una entrada de campos_editados (§4.2.2): qué campo de fuente tocó una persona."""

    campo: str
    autor: str | None = None
    actualizado_en: datetime | None = None


class Personaje(BaseModel):
    """Fila de la tabla personaje, con los tipos compuestos ya descompuestos.

    El `id` interno no se publica: el cliente usa `slug`, la clave de la URL y del
    documento. La columna sigue en PostgreSQL y en el CSV de 23 columnas.
    """

    id: int = Field(exclude=True)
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
    varitas: str | None = None
    ubicacion: Ubicacion | None
    retrato_ref: str | None
    video_ref: str | None
    #: URL absoluta que puede pedir un móvil: `retrato_ref` es una ruta de disco
    #: relativa a `data/`, no una URL. La rellena la ruta HTTP desde esta petición.
    retrato_url: str | None = None
    video_url: str | None = None
    video_duracion_s: int | None
    import_id: UUID | None
    actualizado_en: datetime
    row_hash: str
    borrado_en: datetime | None
    campos_editados: list[CampoEditado]
    #: Marcas del documento XML (`control`). La rellena la ruta HTTP de la ficha; es null
    #: en los listados o si BaseX no está disponible.
    campos_editados_xml: list[CampoEditado] | None = None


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
    sin cambios informe 0 actualizaciones. `retrato_url` no entra en la huella: es la
    imagen de la fuente y sirve para descargar el retrato una sola vez.

    No hay `descripcion`: PotterDB no la trae y el contrato §4.2.1 la declara editorial.
    La columna de PostgreSQL y la API la conservan; la importación nunca la escribe.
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
    patronus: str | None = None
    vivo: bool | None = None
    alias: list[str] = Field(default_factory=list)
    varita: Varita | None = None
    varitas: str | None = None
    ubicacion: Ubicacion | None = None
    retrato_ref: str | None = None
    retrato_url: str | None = None
    video_ref: str | None = None
    video_duracion_s: int | None = None


class PersonajePatch(BaseModel):
    """Campos que un PATCH puede escribir; los de fuente se marcan en campos_editados.

    `rol`, `descripcion` y `ubicacion` son operativos (la fuente no los pisa), así que se
    escriben sin marca. `ubicacion` admite el nombre heredado `muggle` de los clientes.
    """

    model_config = ConfigDict(populate_by_name=True, extra="forbid")

    nombre: Nombre | None = Field(default=None, max_length=MAX_NOMBRE)
    nombre_original: Texto | None = None
    especie: Texto | None = None
    genero: Texto | None = None
    casa: Texto | None = Field(default=None, max_length=MAX_CASA)
    rol: Rol | None = Field(default=None, max_length=MAX_ROL)
    descripcion: Texto | None = Field(default=None, max_length=MAX_DESCRIPCION)
    patronus: Texto | None = None
    alias: Alias | None = None
    varita: Varita | None = None
    varitas: Texto | None = Field(default=None, max_length=MAX_VARITAS)
    ubicacion: Ubicacion | None = Field(
        default=None,
        validation_alias=AliasChoices("ubicacion", "muggle"),
    )

    @field_validator("casa")
    @classmethod
    def _casa_conocida(cls, valor: str | None) -> str | None:
        """Unifica mayúsculas y minúsculas de las casas conocidas."""
        if valor is None:
            return None
        return CASAS.get(valor.casefold(), valor)

    @model_validator(mode="after")
    def _al_menos_un_campo(self) -> Self:
        """Un PATCH sin campos no es una modificación: se rechaza con 400."""

        if not self.model_fields_set:
            raise ValueError("el PATCH no trae ningún campo que cambiar")
        return self


SLUG_PATTERN = _SLUG_PATTERN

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
    servidor con estos mismos campos. Mismas longitudes y reglas que `PersonajePatch`;
    `ubicacion` acepta también el nombre heredado `muggle`, y el alta crea además su
    ficha documental en BaseX.
    """

    model_config = ConfigDict(populate_by_name=True, extra="forbid")

    slug: str = Field(min_length=1, max_length=MAX_SLUG, pattern=_SLUG_PATTERN)
    nombre: Nombre = Field(min_length=1, max_length=MAX_NOMBRE)
    potterdb_id: str | None = Field(default=None, max_length=120)
    nombre_original: Texto | None = None
    especie: Texto | None = None
    genero: Texto | None = None
    casa: Texto | None = Field(default=None, max_length=MAX_CASA)
    rol: Rol | None = Field(default=None, max_length=MAX_ROL)
    descripcion: Texto | None = Field(default=None, max_length=MAX_DESCRIPCION)
    patronus: Texto | None = None
    alias: Alias = Field(default_factory=list)
    varita: Varita | None = None
    varitas: Texto | None = Field(default=None, max_length=MAX_VARITAS)
    ubicacion: Ubicacion | None = Field(
        default=None,
        validation_alias=AliasChoices("ubicacion", "muggle"),
    )

    @field_validator("potterdb_id")
    @classmethod
    def _potterdb_no_vacio(cls, valor: str | None) -> str | None:
        """La columna es UNIQUE y no admite la cadena vacía (migración 006)."""

        if valor is not None and not valor.strip():
            raise ValueError("potterdb_id no puede estar vacío")
        return valor

    @field_validator("casa")
    @classmethod
    def _casa_conocida(cls, valor: str | None) -> str | None:
        """Unifica mayúsculas y minúsculas de las casas conocidas."""
        if valor is None:
            return None
        return CASAS.get(valor.casefold(), valor)

    @model_validator(mode="after")
    def _ubicacion_completa(self) -> Self:
        """Exige un nombre de lugar cuando hay ubicación."""
        if self.ubicacion is not None and not self.ubicacion.nombre_lugar.strip():
            raise ValueError("el nombre del lugar no puede estar vacío")
        return self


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
