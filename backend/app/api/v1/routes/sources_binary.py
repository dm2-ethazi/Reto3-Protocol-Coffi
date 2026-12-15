"""Capa binary de /sources (§3, §4.8): lectura y CRUD de medios.

La capa binaria solo se escribe en las rutas de medios; aquí se expone la misma capa
como vista (`GET`) y se permite publicar una subida ya cerrada o borrar un medio, sin
abrir una segunda verdad: los bytes están en data/media y los metadatos en `medio`.
"""

import logging
from typing import Annotated, Literal

from fastapi import APIRouter, Depends, Path, Query, Response, status

from app.api.deps import get_conexion, get_media_service
from app.core.errors import ValidationFailedError
from app.core.security import get_current_client
from app.models.errors import ErrorResponse
from app.models.media import CierreSubida, Medio, ResultadoRetrato, ResultadoVideo
from app.repositories.conexion import Conexion
from app.services.media import ServicioMedios

logger = logging.getLogger("anuario.sources.binary")

router = APIRouter(
    prefix="/sources/binary",
    tags=["capa binary"],
    dependencies=[Depends(get_current_client)],
)

SlugPath = Annotated[
    str,
    Path(min_length=1, max_length=120, pattern=r"^[a-z0-9]+(?:-[a-z0-9]+)*$"),
]
Medios = Annotated[ServicioMedios, Depends(get_media_service)]
ConexionDep = Annotated[Conexion, Depends(get_conexion)]
TipoQuery = Annotated[
    Literal["retrato", "video"],
    Query(description="Medio que se retira de data/media y de la tabla medio"),
]

_COMUNES: dict[int | str, dict[str, object]] = {
    401: {"model": ErrorResponse, "description": "Token ausente o inválido"},
    404: {"model": ErrorResponse, "description": "El personaje o el medio no existe"},
}


@router.get(
    "/characters",
    response_model=list[Medio],
    summary="Medios publicados de toda la capa binaria",
    description="Metadatos (ruta, MIME, sha256, dimensiones) de cada medio en data/media.",
    responses=_COMUNES,
)
def listar_medios(medios: Medios) -> list[Medio]:
    """Lista los metadatos de todos los medios publicados; los bytes no viajan."""

    return medios.todos()


@router.get(
    "/characters/{slug}",
    response_model=list[Medio],
    summary="Medios de un personaje",
    description="Retrato y vídeo del personaje con sus metadatos; los bytes no se incluyen.",
    responses=_COMUNES,
)
def medios_de_personaje(slug: SlugPath, medios: Medios) -> list[Medio]:
    """Metadatos de los medios del personaje; 404 si no existe."""

    return medios.medios(slug)


@router.put(
    "/characters/{slug}",
    response_model=ResultadoRetrato | ResultadoVideo,
    summary="Publica una subida ya recibida",
    description=(
        "Cierra la sesión abierta con POST /uploads y escribe el medio en data/media. "
        "La escritura binaria no cambia ningún campo de fuente del personaje."
    ),
    responses={
        **_COMUNES,
        400: {"model": ErrorResponse, "description": "La subida pertenece a otro personaje"},
        413: {"model": ErrorResponse, "description": "MEDIA_TOO_LARGE"},
        422: {"model": ErrorResponse, "description": "VIDEO_TOO_LONG o VIDEO_UNREADABLE"},
    },
)
def publicar_subida(
    slug: SlugPath,
    cierre: CierreSubida,
    medios: Medios,
    conexion: ConexionDep,
) -> ResultadoRetrato | ResultadoVideo:
    """Cierra la sesión, confirma el medio y devuelve retrato o vídeo según el contenido."""

    resultado = medios.cerrar_sesion(cierre.subida_id, slug)
    conexion.commit()
    if isinstance(resultado, ResultadoRetrato):
        return resultado
    if isinstance(resultado, ResultadoVideo):
        return resultado
    raise ValidationFailedError("La subida no produjo ningún medio")


@router.delete(
    "/characters/{slug}",
    status_code=status.HTTP_204_NO_CONTENT,
    summary="Retira un medio",
    description="Borra la fila de `medio` y sus ficheros, siempre dentro de data/media.",
    responses=_COMUNES,
)
def borrar_medio(
    slug: SlugPath,
    tipo: TipoQuery,
    medios: Medios,
    conexion: ConexionDep,
) -> Response:
    """Borra la fila y los ficheros del medio; 404 MEDIA_NOT_FOUND si no existe."""

    medios.borrar(slug, tipo)
    conexion.commit()
    return Response(status_code=status.HTTP_204_NO_CONTENT)
