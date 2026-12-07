"""Mantenimiento de la persistencia: verify, reconcile y rebuild (contrato §4.6, #15)."""

from datetime import datetime
from typing import Literal

from pydantic import BaseModel, Field, computed_field

ModoPersistencia = Literal["verify", "reconcile", "rebuild"]

TipoIncidencia = Literal[
    "documento_ausente",
    "documento_huerfano",
    "documento_duplicado",
    "documento_ilegible",
    "coleccion_incorrecta",
    "potterdb_distinto",
    "marca_en_dos_almacenes",
    "vivo_desfasado",
    "medio_sin_fichero",
    "medio_fuera_de_media",
    "medio_sin_huella",
    "medio_checksum_distinto",
    "medio_huerfano",
    "referencia_sin_medio",
    "snapshot_corrupto",
    "snapshot_medio_sin_registro",
]


class IdentidadFila(BaseModel):
    """Lo que verify lee de cada fila de `personaje` (borradas incluidas)."""

    slug: str
    casa: str | None
    potterdb_id: str | None
    nombre: str
    alias: list[str] = Field(default_factory=list)
    vivo: bool | None
    campos_editados: list[str] = Field(default_factory=list)
    borrado: bool = False
    retrato_ref: str | None = None
    video_ref: str | None = None


class Incidencia(BaseModel):
    """Una diferencia entre almacenes; verify informa y no corrige."""

    tipo: TipoIncidencia
    slug: str | None = None
    detalle: str


class Revisados(BaseModel):
    """Cuánto se ha comparado en la ejecución."""

    personajes_vivos: int = 0
    personajes_borrados: int = 0
    documentos: int = 0
    medios: int = 0
    ficheros: int = 0
    snapshot: str | None = Field(default=None, description="Último snapshot ANR1 comprobado")


class InformePersistencia(BaseModel):
    """Resultado de una ejecución de /persistence/run."""

    modo: ModoPersistencia
    revisados: Revisados = Field(default_factory=Revisados)
    incidencias: list[Incidencia] = Field(
        default_factory=list, description="Lo que sigue pendiente al terminar"
    )
    corregidas: list[Incidencia] = Field(
        default_factory=list, description="Solo reconcile: lo que se ha creado o rellenado"
    )
    snapshot_id: str | None = Field(default=None, description="Solo rebuild: snapshot nuevo")

    @computed_field  # type: ignore[prop-decorator]
    @property
    def por_tipo(self) -> dict[str, int]:
        """Incidencias agrupadas por tipo: el resumen que se lee de un vistazo."""

        conteo: dict[str, int] = {}
        for incidencia in self.incidencias:
            conteo[incidencia.tipo] = conteo.get(incidencia.tipo, 0) + 1
        return conteo


class PeticionPersistencia(BaseModel):
    """Cuerpo de POST /persistence/run."""

    modo: ModoPersistencia = Field(description="verify informa, reconcile crea, rebuild indexa")


class RunAceptado(BaseModel):
    """Respuesta 202 de POST /persistence/run."""

    run_id: str
    modo: ModoPersistencia


class EstadoRun(BaseModel):
    """Estado persistido de una ejecución: quién lanzó qué, cuándo y con qué resultado."""

    run_id: str
    modo: ModoPersistencia
    estado: Literal["en_curso", "ok", "error"]
    cliente: str | None = None
    iniciado_en: datetime
    terminado_en: datetime | None = None
    informe: InformePersistencia | None = None
    error: str | None = None
