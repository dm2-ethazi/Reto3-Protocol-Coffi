"""Rutas de medios (§3, §4.7 y §6.1): retrato, vídeo por trozos, ubicación y Range.

La capa binaria es dueña de `data/media`: aquí solo se recibe el cuerpo, se delega en
`ServicioMedios` y se devuelve el JSON o el fichero. El cuerpo de un Quick Tunnel está
limitado a 100 MB, así que el vídeo de hasta 200 MB entra por trozos de 5 MB.
"""

import re
import secrets
import tempfile
from collections.abc import AsyncIterator
from pathlib import Path
from typing import Annotated, Literal

from fastapi import APIRouter, Depends, Query, Request, Response, status
from fastapi import Path as PathParam
from fastapi.responses import StreamingResponse
from starlette.concurrency import run_in_threadpool

from app.api.deps import get_conexion, get_media_service
from app.core.errors import ValidationFailedError
from app.core.security import get_current_client
from app.models.errors import ErrorResponse
from app.models.media import (
    CierreSubida,
    EstadoSubida,
    NuevaSubida,
    ResultadoRetrato,
    ResultadoUbicacion,
    ResultadoVideo,
    SesionSubida,
    TrozoSubido,
)
from app.models.personaje import Ubicacion
from app.repositories.conexion import Conexion
from app.services.media import ServicioMedios, leer_trozo

router = APIRouter(tags=["medios"], dependencies=[Depends(get_current_client)])

SlugPath = Annotated[
    str,
    PathParam(
        min_length=1,
        max_length=120,
        pattern=r"^[a-z0-9]+(?:-[a-z0-9]+)*$",
        description="Slug en minúsculas y guiones, por ejemplo harry-potter",
    ),
]
TipoPath = Annotated[
    Literal["retrato", "video"],
    PathParam(description="Tipo de medio servido desde data/media"),
]
Medios = Annotated[ServicioMedios, Depends(get_media_service)]
ConexionDep = Annotated[Conexion, Depends(get_conexion)]

_SIN_TOKEN: dict[str, object] = {
    "model": ErrorResponse,
    "description": "Token ausente o inválido",
}
_NO_ENCONTRADO: dict[str, object] = {
    "model": ErrorResponse,
    "description": "El personaje o el medio no existe",
}
_COMUNES: dict[int | str, dict[str, object]] = {
    401: _SIN_TOKEN,
    404: _NO_ENCONTRADO,
}


async def _leer_fichero(request: Request) -> bytes:
    """Acepta cuerpo binario directo o multipart/form-data con un fichero."""

    tipo = request.headers.get("content-type", "")
    if tipo.startswith("multipart/form-data") or tipo.startswith(
        "application/x-www-form-urlencoded"
    ):
        formulario = await request.form()
        for nombre in ("retrato", "video", "archivo", "file"):
            valor = formulario.get(nombre)
            leer = getattr(valor, "read", None)
            if leer is not None:
                contenido: bytes = await leer()
                return contenido
        raise ValidationFailedError("El formulario no trae ningún fichero")
    return await request.body()


@router.put(
    "/characters/{slug}/portrait",
    response_model=ResultadoRetrato,
    summary="Sube el retrato de un personaje",
    description=(
        "JPEG, PNG o WebP de hasta 8 MB y 2048 px de lado. Se comprueba el contenido real, se "
        "reescala en el servidor y se publica en data/media con sha256. Acepta el cuerpo "
        "binario directo o multipart/form-data."
    ),
    responses={
        **_COMUNES,
        200: {"description": "Retrato publicado"},
        413: {"model": ErrorResponse, "description": "MEDIA_TOO_LARGE: más de 8 MB"},
        415: {"model": ErrorResponse, "description": "MEDIA_TYPE_UNSUPPORTED: no es JPEG/PNG"},
    },
)
async def subir_retrato(
    slug: SlugPath,
    request: Request,
    medios: Medios,
    conexion: ConexionDep,
    origen: Annotated[
        Literal["camara", "galeria"] | None,
        Query(description="Autorretrato desde cámara o galería (§6.1)"),
    ] = None,
) -> ResultadoRetrato:
    """Lee el cuerpo, valida y publica el retrato y confirma la fila en la misma petición.

    El trabajo pesado (decodificar, reescalar y escribir) corre fuera del bucle de eventos
    para no bloquear al resto de peticiones.
    """

    datos = await _leer_fichero(request)
    resultado = await run_in_threadpool(medios.guardar_retrato, slug, datos, origen=origen)
    conexion.commit()
    return resultado


@router.put(
    "/characters/{slug}/video",
    response_model=ResultadoVideo,
    summary="Publica el vídeo de presentación",
    description=(
        "MP4 de hasta 60 s y 200 MB. Con una sesión de POST /uploads ya subida se envía "
        '{"subida_id"}; también admite el fichero entero. Se valida con ffprobe, se '
        "transcodifica a H.264/AAC y se sirve con Range y ETag."
    ),
    responses={
        **_COMUNES,
        200: {"description": "Vídeo publicado"},
        400: {"model": ErrorResponse, "description": "La sesión no cuadra con el personaje"},
        413: {"model": ErrorResponse, "description": "MEDIA_TOO_LARGE: más de 200 MB"},
        422: {
            "model": ErrorResponse,
            "description": "VIDEO_TOO_LONG o VIDEO_UNREADABLE",
        },
    },
)
async def subir_video(
    slug: SlugPath,
    request: Request,
    medios: Medios,
    conexion: ConexionDep,
) -> ResultadoVideo:
    """Cierra una sesión de `/uploads` o valida el fichero entero y lo publica.

    El fichero completo se escribe en un temporal y se borra siempre al terminar, para no
    dejar restos en disco si ffprobe o la transcodificación fallan.
    """

    tipo = request.headers.get("content-type", "")
    if tipo.startswith("application/json"):
        datos = await request.json()
        if not isinstance(datos, dict):
            raise ValidationFailedError('El cuerpo debe ser {"subida_id": "…"}')
        cierre = CierreSubida.model_validate(datos)
        resultado = await run_in_threadpool(medios.cerrar_sesion, cierre.subida_id, slug)
        if not isinstance(resultado, ResultadoVideo):
            raise ValidationFailedError("Esa subida no es un vídeo")
        conexion.commit()
        return resultado

    contenido = await _leer_fichero(request)
    if not contenido:
        raise ValidationFailedError("El vídeo está vacío")
    temporal = Path(tempfile.gettempdir()) / f"coffi-video-{secrets.token_hex(8)}.mp4"
    try:
        temporal.write_bytes(contenido)
        resultado = await run_in_threadpool(medios.guardar_video, slug, temporal)
        conexion.commit()
        return resultado
    finally:
        temporal.unlink(missing_ok=True)


@router.put(
    "/characters/{slug}/location",
    response_model=ResultadoUbicacion,
    summary="Escribe el lugar muggle del personaje",
    description="Q4: sustituye TIPO_UBICACION completo; fuera de rango devuelve 400.",
    responses={
        **_COMUNES,
        400: {"model": ErrorResponse, "description": "LOCATION_OUT_OF_RANGE"},
    },
)
def actualizar_ubicacion(
    slug: SlugPath,
    ubicacion: Ubicacion,
    medios: Medios,
    conexion: ConexionDep,
) -> ResultadoUbicacion:
    """Sustituye la ubicación completa y confirma; fuera de rango el servicio da 400."""

    resultado = ResultadoUbicacion(ubicacion=medios.actualizar_ubicacion(slug, ubicacion))
    conexion.commit()
    return resultado


@router.get(
    "/characters/{slug}/media/{tipo}",
    response_class=Response,
    summary="Sirve un medio con Range y ETag",
    description=(
        "Bytes desde data/media. El ETag es el sha256 publicado; Range permite que Unity "
        "empiece a reproducir el vídeo antes de descargarlo entero."
    ),
    responses={
        **_COMUNES,
        200: {"description": "Fichero completo", "content": {"application/octet-stream": {}}},
        206: {"description": "Tramo pedido con Range"},
        304: {"description": "El ETag coincide: no hay cuerpo"},
        416: {"description": "Rango fuera del fichero"},
    },
)
def servir_medio(
    slug: SlugPath,
    tipo: TipoPath,
    request: Request,
    medios: Medios,
) -> Response:
    """Resuelve el fichero publicado y delega en `_respuesta_rango` el ETag y el Range."""

    ruta, mime, sha256 = medios.fichero(slug, tipo)
    return _respuesta_rango(ruta, mime, sha256, request)


@router.delete(
    "/characters/{slug}/media/{tipo}",
    status_code=status.HTTP_204_NO_CONTENT,
    summary="Borra el retrato o el vídeo del personaje",
    description=(
        "Retira la fila de `medio`, sus ficheros de data/media y la referencia de la ficha. "
        "404 MEDIA_NOT_FOUND si el personaje no tiene ese medio."
    ),
    responses={**_COMUNES, 204: {"description": "Medio borrado"}},
)
def borrar_medio(
    slug: SlugPath,
    tipo: TipoPath,
    medios: Medios,
    conexion: ConexionDep,
) -> Response:
    """Borra la fila y los ficheros del medio; 404 MEDIA_NOT_FOUND si no existe."""

    medios.borrar(slug, tipo)
    conexion.commit()
    return Response(status_code=status.HTTP_204_NO_CONTENT)


@router.post(
    "/uploads",
    status_code=status.HTTP_201_CREATED,
    response_model=SesionSubida,
    summary="Abre una subida reanudable de 5 MB por trozo",
    description=(
        "201 {subida_id, chunk_size}. Los trozos se envían con "
        "PUT /uploads/{subida_id}?offset=N; el vídeo se cierra con "
        'PUT /characters/{slug}/video y {"subida_id"}.'
    ),
    responses={**_COMUNES, 201: {"description": "Sesión creada"}},
)
def abrir_subida(datos: NuevaSubida, medios: Medios) -> SesionSubida:
    """Abre la sesión reanudable y devuelve su id y el tamaño de trozo acordado."""

    return medios.abrir_sesion(datos)


@router.get(
    "/uploads/{subida_id}",
    response_model=EstadoSubida,
    summary="Estado de una subida",
    description="Bytes recibidos y total declarado: permite reanudar desde el último trozo.",
    responses=_COMUNES,
)
def estado_subida(subida_id: str, medios: Medios) -> EstadoSubida:
    """Devuelve los bytes recibidos y el total declarado para reanudar la subida."""

    return medios.estado_sesion(subida_id)


@router.put(
    "/uploads/{subida_id}",
    response_model=TrozoSubido,
    summary="Añade un trozo en su desplazamiento",
    description=(
        "Cuerpo binario del trozo (5 MB). `offset` debe ser exactamente lo ya recibido; "
        "un hueco devuelve 400 para que el cliente reanude desde GET /uploads/{id}."
    ),
    responses={
        **_COMUNES,
        400: {"model": ErrorResponse, "description": "El trozo no continúa la subida"},
        413: {"model": ErrorResponse, "description": "MEDIA_TOO_LARGE"},
    },
)
async def subir_trozo(
    subida_id: str,
    request: Request,
    medios: Medios,
    offset: Annotated[int, Query(ge=0)] = 0,
) -> TrozoSubido:
    """Añade el trozo en `offset`; si no continúa lo ya recibido, el servicio da 400."""

    datos = await request.body()
    return await run_in_threadpool(medios.recibir_trozo, subida_id, offset, datos)


@router.delete(
    "/uploads/{subida_id}",
    status_code=status.HTTP_204_NO_CONTENT,
    summary="Descarta una subida a medias",
    responses=_COMUNES,
)
def descartar_subida(subida_id: str, medios: Medios) -> Response:
    """Descarta la sesión y sus trozos temporales; 404 si la sesión no existe."""

    medios.descartar_sesion(subida_id)
    return Response(status_code=status.HTTP_204_NO_CONTENT)


_PATRON_RANGO = re.compile(r"^bytes=(\d*)-(\d*)$")


def _respuesta_rango(
    ruta: Path,
    mime: str,
    sha256: str | None,
    request: Request,
) -> Response:
    """200 completo, 206 con Content-Range, 304 si el ETag coincide y 416 si no cuadra."""

    tamano = ruta.stat().st_size
    etag = f'"{sha256}"' if sha256 else f'"{tamano}-{int(ruta.stat().st_mtime)}"'
    if request.headers.get("if-none-match") in {etag, "*"}:
        return Response(status_code=304, headers={"ETag": etag})

    cabeceras = {
        "ETag": etag,
        "Accept-Ranges": "bytes",
        "Cache-Control": "public, max-age=3600",
    }
    rango = request.headers.get("range")
    if not rango:
        cabeceras["Content-Length"] = str(tamano)
        return StreamingResponse(
            _trozos(ruta, 0, tamano - 1),
            media_type=mime,
            headers=cabeceras,
        )

    coincidencia = _PATRON_RANGO.fullmatch(rango.strip())
    if coincidencia is None or (not coincidencia.group(1) and not coincidencia.group(2)):
        return _fuera_de_rango(tamano)
    if coincidencia.group(1):
        inicio = int(coincidencia.group(1))
        fin = int(coincidencia.group(2)) if coincidencia.group(2) else tamano - 1
    else:
        sufijo = int(coincidencia.group(2))
        inicio = max(0, tamano - sufijo)
        fin = tamano - 1
    if inicio >= tamano or inicio > fin:
        return _fuera_de_rango(tamano)
    fin = min(fin, tamano - 1)
    cabeceras["Content-Range"] = f"bytes {inicio}-{fin}/{tamano}"
    cabeceras["Content-Length"] = str(fin - inicio + 1)
    return StreamingResponse(
        _trozos(ruta, inicio, fin),
        status_code=206,
        media_type=mime,
        headers=cabeceras,
    )


def _fuera_de_rango(tamano: int) -> Response:
    """416 con `Content-Range: bytes */total`, como pide HTTP para un rango inválido."""

    return Response(status_code=416, headers={"Content-Range": f"bytes */{tamano}"})


async def _trozos(ruta: Path, inicio: int, fin: int) -> AsyncIterator[bytes]:
    """Itera el tramo por bloques para no cargar el vídeo entero en memoria."""

    for bloque in leer_trozo(ruta, inicio, fin):
        yield bloque
