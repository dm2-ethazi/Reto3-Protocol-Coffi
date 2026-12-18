"""Capas de solo lectura de /sources: json, csv y relational (contrato §3 y §4.8).

json es la evidencia de la fuente, csv una proyección calculada y relational la fila de
PostgreSQL, que se escribe por /characters. Cualquier escritura aquí es LAYER_READ_ONLY.
"""

from collections.abc import Iterable
from itertools import islice
from typing import Annotated

from fastapi import APIRouter, Depends, Query
from fastapi.responses import StreamingResponse

from app.api.deps import (
    get_app_settings,
    get_conexion_opcional,
    get_csv_service,
    get_repositorio,
)
from app.api.v1.routes.characters import SlugPath
from app.core.config import Settings
from app.core.errors import CharacterNotFoundError, LayerReadOnlyError
from app.core.security import get_current_client
from app.models.errors import ErrorResponse
from app.models.fuentes import FilaRelacional, PaginaFilas, PaginaRecursosFuente, RecursoFuente
from app.models.personaje import Personaje
from app.repositories.conexion import Conexion
from app.repositories.postgres import RepositorioPostgres
from app.services.csv import ServicioCsv
from app.services.evidencia import FuenteJson

router = APIRouter(prefix="/sources", dependencies=[Depends(get_current_client)])

Pagina = Annotated[int, Query(ge=1)]
Tamano = Annotated[int, Query(ge=1, le=100)]
Repo = Annotated[RepositorioPostgres, Depends(get_repositorio)]
Csv = Annotated[ServicioCsv, Depends(get_csv_service)]

_COMUNES: dict[int | str, dict[str, object]] = {
    401: {"model": ErrorResponse, "description": "Token ausente o inválido"},
    404: {"model": ErrorResponse, "description": "El personaje no existe en la capa"},
    409: {
        "model": ErrorResponse,
        "description": "Sin importación previa o PostgreSQL sin configurar",
    },
}
_CSV: dict[int | str, dict[str, object]] = {
    **_COMUNES,
    200: {"content": {"text/csv": {}}, "description": "CSV de 23 columnas"},
}


def get_fuente_json(settings: Annotated[Settings, Depends(get_app_settings)]) -> FuenteJson:
    """Evidencia cruda de `data/raw/potterdb`."""

    return FuenteJson(settings.potterdb_dir)


@router.get(
    "/json/characters",
    response_model=PaginaRecursosFuente,
    tags=["capa json"],
    summary="Evidencia JSON de PotterDB, paginada",
    responses=_COMUNES,
)
def listar_json(
    fuente: Annotated[FuenteJson, Depends(get_fuente_json)],
    page: Pagina = 1,
    size: Tamano = 25,
) -> PaginaRecursosFuente:
    """Recursos en el orden de las páginas guardadas."""

    recursos = fuente.recursos()
    previos = sum(1 for _ in islice(recursos, (page - 1) * size))
    items = list(islice(recursos, size))
    total = previos + len(items) + sum(1 for _ in recursos)
    return PaginaRecursosFuente(items=items, page=page, size=size, total=total)


@router.get(
    "/json/characters/{slug}",
    response_model=RecursoFuente,
    tags=["capa json"],
    summary="Evidencia JSON de un personaje",
    responses=_COMUNES,
)
def ver_json(
    slug: SlugPath,
    fuente: Annotated[FuenteJson, Depends(get_fuente_json)],
    conexion: Annotated[Conexion | None, Depends(get_conexion_opcional)],
) -> RecursoFuente:
    """El slug local puede llevar sufijo: si hay fila, manda su `potterdb_id`."""

    fila = None if conexion is None else RepositorioPostgres(conexion).fila_personaje(slug)
    recurso = fuente.buscar(slug, fila.potterdb_id if fila else None)
    if recurso is None:
        raise CharacterNotFoundError(f"«{slug}» no está en la evidencia JSON")
    return recurso


@router.get(
    "/csv/characters",
    response_class=StreamingResponse,
    tags=["capa csv"],
    summary="Proyección CSV de 23 columnas",
    responses=_CSV,
)
def listar_csv(servicio: Csv) -> StreamingResponse:
    """La misma proyección que la exportación, sin adjunto."""

    return _respuesta_csv(servicio.exportar())


@router.get(
    "/csv/characters/{slug}",
    response_class=StreamingResponse,
    tags=["capa csv"],
    summary="Cabecera y fila CSV de un personaje",
    responses=_CSV,
)
def ver_csv(slug: SlugPath, servicio: Csv, repo: Repo) -> StreamingResponse:
    """404 si no hay fila con ese slug."""

    return _respuesta_csv(servicio.proyectar([_fila(repo, slug)]))


@router.get(
    "/relational/characters",
    response_model=PaginaFilas,
    tags=["capa relational"],
    summary="Filas de la tabla personaje, paginadas",
    responses=_COMUNES,
)
def listar_filas(repo: Repo, page: Pagina = 1, size: Tamano = 25) -> PaginaFilas:
    """Todas las filas por slug, lápidas incluidas."""

    filas = repo.pagina_filas(limite=size, desde=(page - 1) * size)
    return PaginaFilas(
        items=[_relacional(f) for f in filas], page=page, size=size, total=repo.contar_filas()
    )


@router.get(
    "/relational/characters/{slug}",
    response_model=FilaRelacional,
    tags=["capa relational"],
    summary="Fila de un personaje con sus tipos compuestos",
    responses=_COMUNES,
)
def ver_fila(slug: SlugPath, repo: Repo) -> FilaRelacional:
    """404 si no hay fila con ese slug."""

    return _relacional(_fila(repo, slug))


def _respuesta_csv(lineas: Iterable[str]) -> StreamingResponse:
    """Envía las líneas CSV en flujo, en UTF-8."""
    return StreamingResponse(lineas, media_type="text/csv; charset=utf-8")


def _fila(repo: RepositorioPostgres, slug: str) -> Personaje:
    """La fila del personaje, o 404 si no existe."""
    fila = repo.fila_personaje(slug)
    if fila is None:
        raise CharacterNotFoundError(f"No hay fila con slug «{slug}»")
    return fila


def _relacional(personaje: Personaje) -> FilaRelacional:
    """Pasa la ficha al modelo de la capa relacional."""
    return FilaRelacional.model_validate({**personaje.model_dump(), "id": personaje.id})


def _solo_lectura() -> None:
    """Rechaza cualquier escritura en las capas json, csv y relational."""
    raise LayerReadOnlyError("Las capas json, csv y relational son de solo lectura")


for _capa in ("json", "csv", "relational"):
    for _ruta in (f"/{_capa}", f"/{_capa}/{{resto:path}}"):
        router.add_api_route(
            _ruta,
            _solo_lectura,
            methods=["POST", "PUT", "PATCH", "DELETE"],
            include_in_schema=False,
        )
