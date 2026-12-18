"""CRUD de /characters y /houses (contrato §3, issue #7).

Cada escritura va a la capa dueña del campo: la identidad y los campos operativos viven
en PostgreSQL, así que aquí no se toca BaseX salvo para retirar el documento del
personaje borrado, como pide la fila DELETE de §3.
"""

import logging
from typing import Annotated

from fastapi import APIRouter, Depends, Path, Query, Request, Response, status

from app.api.deps import get_app_settings, get_conexion, get_repositorio, get_xml_service
from app.core.config import Settings
from app.core.errors import AnuarioError, ValidationFailedError
from app.core.limpieza import rol as normalizar_rol
from app.core.rutas import confinada
from app.core.security import ClientIdentity, get_current_client
from app.models.documento import FichaNarrativa
from app.models.errors import ErrorResponse
from app.models.personaje import (
    Casa,
    OrdenPersonajes,
    PaginaPersonajes,
    Personaje,
    PersonajeNuevo,
    PersonajePatch,
)
from app.models.restauracion import PeticionRestauracion, ResultadoRestauracion
from app.repositories.conexion import Conexion
from app.repositories.postgres import RepositorioPostgres
from app.services.evidencia import FuenteJson
from app.services.restauracion import ServicioRestauracion
from app.services.xml import ServicioXml

logger = logging.getLogger("anuario.characters")

SLUG_PATTERN = r"^[a-z0-9]+(?:-[a-z0-9]+)*$"

SlugPath = Annotated[
    str,
    Path(
        min_length=1,
        max_length=120,
        pattern=SLUG_PATTERN,
        description="Slug en minúsculas y guiones, por ejemplo harry-potter",
    ),
]

_SIN_TOKEN: dict[str, object] = {
    "model": ErrorResponse,
    "description": "Token ausente o inválido",
}
_NO_ENCONTRADO: dict[str, object] = {
    "model": ErrorResponse,
    "description": "El personaje no existe",
}
_SIN_POSTGRES: dict[str, object] = {
    "model": ErrorResponse,
    "description": "PostgreSQL sin configurar",
}
_INVALIDO: dict[str, object] = {
    "model": ErrorResponse,
    "description": "Campo obligatorio ausente, tipo incorrecto o valor fuera de dominio",
}

router = APIRouter(tags=["personajes"], dependencies=[Depends(get_current_client)])


@router.get(
    "/characters",
    response_model=PaginaPersonajes,
    summary="Lista personajes paginados con filtros",
    description=(
        "Filtra por texto, casa y rol. Solo devuelve fichas con nombre propio; el `id` "
        "interno no se publica. `q` busca por palabra o prefijo de palabra en el "
        "nombre propio y en los alias, sin distinguir mayúsculas ni tildes, con los símbolos "
        "como separadores y sin coincidir con trozos de otra palabra, con nombres "
        "descriptivos de la fuente ni con alias prestados; ordena primero el nombre exacto "
        "y después el prefijo. "
        "Devuelve {items, page, size, total}; page empieza en 1, size va de 1 a 100 y "
        "vale 25 por defecto (§3)."
    ),
    responses={401: _SIN_TOKEN, 409: _SIN_POSTGRES},
)
def listar_personajes(
    request: Request,
    repositorio: Annotated[RepositorioPostgres, Depends(get_repositorio)],
    settings: Annotated[Settings, Depends(get_app_settings)],
    q: Annotated[str | None, Query(min_length=1, max_length=120)] = None,
    house: Annotated[str | None, Query(max_length=20)] = None,
    role: Annotated[str | None, Query(max_length=30)] = None,
    page: Annotated[int, Query(ge=1)] = 1,
    size: Annotated[int, Query(ge=1, le=100)] = 25,
    sort: Annotated[OrdenPersonajes, Query()] = "nombre",
) -> PaginaPersonajes:
    """Listado desde PostgreSQL con el total que necesita el paginador del cliente."""

    # El filtro acepta el dominio del anuario y sus sinónimos (estudiante, profesor…);
    # un rol fuera del anuario es un valor inválido, no un filtro vacío.
    rol = None
    if role is not None:
        rol = normalizar_rol(role)
        if rol is None:
            raise ValidationFailedError("role debe ser alumnado o profesorado")
    items = repositorio.listar(
        casa=house,
        rol=rol,
        q=q,
        limite=size,
        desde=(page - 1) * size,
        orden=sort,
    )
    total = repositorio.contar(casa=house, rol=rol, q=q)
    return PaginaPersonajes(
        items=[_con_urls(personaje, request, settings) for personaje in items],
        page=page,
        size=size,
        total=total,
    )


@router.get(
    "/characters/{slug}",
    response_model=Personaje,
    summary="Ficha completa de un personaje",
    description=(
        "Identidad, casa, rol, varita, alias, medios y ubicación de un slug vivo. "
        "El `id` interno no se publica; la clave es el slug. `campos_editados` son las "
        "marcas de PostgreSQL y `campos_editados_xml` las del documento (null sin BaseX)."
    ),
    responses={401: _SIN_TOKEN, 404: _NO_ENCONTRADO, 409: _SIN_POSTGRES},
)
def detalle_personaje(
    slug: SlugPath,
    request: Request,
    repositorio: Annotated[RepositorioPostgres, Depends(get_repositorio)],
    settings: Annotated[Settings, Depends(get_app_settings)],
    xml: Annotated[ServicioXml | None, Depends(get_xml_service)],
) -> Personaje:
    """Devuelve la ficha o CHARACTER_NOT_FOUND si no existe (o está borrada)."""

    return _ficha(repositorio.detalle(slug), request, settings, xml)


@router.post(
    "/characters",
    status_code=status.HTTP_201_CREATED,
    response_model=Personaje,
    summary="Da de alta un personaje",
    description=(
        "201 con Location; 409 SLUG_ALREADY_EXISTS si el slug existe. Los campos de fuente "
        "enviados quedan marcados como editados para que una reimportación no los pise."
    ),
    responses={
        201: {
            "description": "Personaje creado",
            "headers": {
                "Location": {
                    "description": "Ruta de la ficha recién creada",
                    "schema": {"type": "string"},
                }
            },
        },
        400: _INVALIDO,
        401: _SIN_TOKEN,
        404: {"model": ErrorResponse, "description": "La casa indicada no existe"},
        409: {
            "model": ErrorResponse,
            "description": "Slug repetido o PostgreSQL sin configurar",
        },
        503: {"model": ErrorResponse, "description": "BaseX no está disponible"},
    },
)
def crear_personaje(
    datos: PersonajeNuevo,
    response: Response,
    request: Request,
    repositorio: Annotated[RepositorioPostgres, Depends(get_repositorio)],
    conexion: Annotated[Conexion, Depends(get_conexion)],
    cliente: Annotated[ClientIdentity, Depends(get_current_client)],
    xml: Annotated[ServicioXml | None, Depends(get_xml_service)],
    settings: Annotated[Settings, Depends(get_app_settings)],
) -> Personaje:
    """Escribe la ficha, su marca y su documento XML en la misma transacción (§4.2.2)."""

    try:
        if datos.casa is not None:
            # La FK daría un 409 genérico; una casa que no existe es un 404 de dominio.
            repositorio.exigir_casa(datos.casa)
        personaje = repositorio.crear(datos, autor=cliente.name)
        if xml is not None:
            # El alta manual también crea su ficha documental: si no, verify la lista
            # como documento_ausente hasta que alguien lance reconcile.
            xml.cargar_narrativa(
                FichaNarrativa(
                    slug=personaje.slug,
                    casa=personaje.casa,
                    potterdb_id=personaje.potterdb_id,
                    nombre=personaje.nombre,
                    alias=personaje.alias,
                )
            )
    except Exception:
        conexion.rollback()
        raise
    conexion.commit()
    response.headers["Location"] = f"/api/v1/characters/{personaje.slug}"
    logger.info("personaje_creado", extra={"slug": personaje.slug, "autor": cliente.name})
    return _ficha(personaje, request, settings, xml)


@router.patch(
    "/characters/{slug}",
    response_model=Personaje,
    summary="Modifica los campos de fuente de un personaje",
    description=(
        "200 con la ficha actualizada; 404 si no existe. Cada columna escrita se añade a "
        "campos_editados en la misma sentencia (§4.2.2). En la misma petición el documento "
        "XML copia el nombre y los alias nuevos y, si cambia la casa, se mueve a su "
        "colección (§4.4)."
    ),
    responses={
        400: _INVALIDO,
        401: _SIN_TOKEN,
        404: _NO_ENCONTRADO,
        409: _SIN_POSTGRES,
        503: {"model": ErrorResponse, "description": "BaseX no está disponible"},
    },
)
def modificar_personaje(
    slug: SlugPath,
    cambios: PersonajePatch,
    request: Request,
    repositorio: Annotated[RepositorioPostgres, Depends(get_repositorio)],
    conexion: Annotated[Conexion, Depends(get_conexion)],
    cliente: Annotated[ClientIdentity, Depends(get_current_client)],
    xml: Annotated[ServicioXml | None, Depends(get_xml_service)],
    settings: Annotated[Settings, Depends(get_app_settings)],
) -> Personaje:
    """Aplica el PATCH y deja la marca del campo con el nombre del cliente."""

    try:
        if "casa" in cambios.model_fields_set and cambios.casa is not None:
            repositorio.exigir_casa(cambios.casa)
        personaje = repositorio.parchear(slug, cambios, autor=cliente.name)
        enviados = cambios.model_fields_set
        # Si BaseX no responde, la petición no se aplica.
        if xml is not None and enviados & {"nombre", "alias"}:
            # Copias del documento; con la casa, todo va en la misma escritura.
            xml.copiar_claves(
                slug,
                nombre=personaje.nombre,
                alias=personaje.alias,
                casa=personaje.casa,
                mover="casa" in enviados,
            )
        elif xml is not None and "casa" in enviados:
            # La casa es la colección del documento.
            xml.mover(slug, personaje.casa)
    except Exception:
        conexion.rollback()
        raise
    conexion.commit()
    logger.info(
        "personaje_modificado",
        extra={"slug": slug, "autor": cliente.name, "campos": list(cambios.model_fields_set)},
    )
    return _ficha(personaje, request, settings, xml)


@router.post(
    "/characters/{slug}/restore-source",
    response_model=ResultadoRestauracion,
    summary="Devuelve campos editados a su valor de PotterDB",
    description=(
        "Borra la marca en el almacén dueño de cada campo (campos_editados o control) y "
        "aplica el valor de la última importación. Es todo o nada. Los campos pedidos que "
        "no estaban editados se devuelven en `omitidos`."
    ),
    responses={
        400: {"model": ErrorResponse, "description": "Algún campo no es restaurable"},
        401: _SIN_TOKEN,
        404: _NO_ENCONTRADO,
        409: {
            "model": ErrorResponse,
            "description": "SOURCE_NOT_IMPORTED o PostgreSQL sin configurar",
        },
        503: {"model": ErrorResponse, "description": "BaseX no está disponible"},
    },
)
def restaurar_fuente(
    slug: SlugPath,
    peticion: PeticionRestauracion,
    request: Request,
    repositorio: Annotated[RepositorioPostgres, Depends(get_repositorio)],
    conexion: Annotated[Conexion, Depends(get_conexion)],
    xml: Annotated[ServicioXml | None, Depends(get_xml_service)],
    settings: Annotated[Settings, Depends(get_app_settings)],
) -> ResultadoRestauracion:
    """Confirma PostgreSQL solo si BaseX también ha aceptado su parte."""

    servicio = ServicioRestauracion(repositorio, xml, FuenteJson(settings.potterdb_dir))
    try:
        personaje, restaurados, omitidos = servicio.restaurar(slug, peticion.campos)
    except Exception:
        conexion.rollback()
        raise
    conexion.commit()
    return ResultadoRestauracion(
        restaurados=restaurados,
        omitidos=omitidos,
        personaje=_ficha(personaje, request, settings, xml),
    )


@router.delete(
    "/characters/{slug}",
    status_code=status.HTTP_204_NO_CONTENT,
    summary="Borra un personaje (lápida)",
    description=(
        "Escribe borrado_en, retira su documento de BaseX y elimina retrato y vídeo. Una "
        "reimportación no resucita un personaje borrado (§4.2.1)."
    ),
    responses={
        204: {"description": "Personaje borrado"},
        401: _SIN_TOKEN,
        404: _NO_ENCONTRADO,
        409: _SIN_POSTGRES,
        503: {"model": ErrorResponse, "description": "BaseX no está disponible"},
    },
)
def borrar_personaje(
    slug: SlugPath,
    repositorio: Annotated[RepositorioPostgres, Depends(get_repositorio)],
    conexion: Annotated[Conexion, Depends(get_conexion)],
    xml: Annotated[ServicioXml | None, Depends(get_xml_service)],
    settings: Annotated[Settings, Depends(get_app_settings)],
) -> Response:
    """Lápida en PostgreSQL y limpieza del documento y de los medios (§3)."""

    personaje = repositorio.detalle(slug)
    if xml is not None:
        # Primero el documento: si BaseX no responde, no se ha borrado nada (503).
        xml.borrar(slug)
    repositorio.borrar(slug)
    repositorio.borrar_medios(slug)
    conexion.commit()
    _limpiar_ficheros(settings, personaje)
    logger.info("personaje_borrado", extra={"slug": slug})
    return Response(status_code=status.HTTP_204_NO_CONTENT)


@router.get(
    "/houses",
    response_model=list[Casa],
    tags=["casas"],
    summary="Casas con su número de personajes",
    description="Las cuatro casas y cuántos personajes vivos tiene cada una (§4.3).",
    responses={401: _SIN_TOKEN, 409: _SIN_POSTGRES},
)
def listar_casas(
    repositorio: Annotated[RepositorioPostgres, Depends(get_repositorio)],
) -> list[Casa]:
    """Conteo por casa resuelto con el LEFT JOIN del repositorio."""

    return repositorio.casas()


def _con_urls(personaje: Personaje, request: Request, settings: Settings) -> Personaje:
    """Añade `retrato_url` y `video_url` absolutas a partir de la petición.

    `retrato_ref` es `media/<slug>/retrato.jpg`, una ruta relativa a `data/`: un móvil no
    puede pedirla y desde otro equipo `127.0.0.1` apunta a otro sitio. La URL sale del
    host por el que entró la petición (el relevo público) o de `PUBLIC_BASE_URL`.
    """

    base = _base_publica(request, settings)
    raiz = f"{base}/api/v1/characters/{personaje.slug}/media"
    return personaje.model_copy(
        update={
            "retrato_url": f"{raiz}/retrato" if personaje.retrato_ref else None,
            "video_url": f"{raiz}/video" if personaje.video_ref else None,
        }
    )


def _ficha(
    personaje: Personaje, request: Request, settings: Settings, xml: ServicioXml | None
) -> Personaje:
    """Ficha con URLs y las marcas «editado» del XML; BaseX caído no tumba la lectura."""

    marcas = None
    if xml is not None:
        try:
            marcas = xml.marcas(personaje.slug)
        except AnuarioError as exc:
            logger.warning(
                "marcas_xml_no_disponibles",
                extra={"slug": personaje.slug, "code": exc.code.value},
            )
    completa = _con_urls(personaje, request, settings)
    return completa.model_copy(update={"campos_editados_xml": marcas})


def _base_publica(request: Request, settings: Settings) -> str:
    """Esquema y host con los que el cliente alcanzó la API.

    Detrás del relevo, el agente pide a `127.0.0.1:8000`, así que el `Host` de la
    petición no sirve: el agente manda `X-Forwarded-Host` y `X-Forwarded-Proto`.
    """

    if settings.public_base_url:
        return settings.public_base_url.rstrip("/")
    host = request.headers.get("x-forwarded-host") or request.headers.get("host")
    if not host:
        return str(request.base_url).rstrip("/")
    esquema = request.headers.get("x-forwarded-proto") or request.url.scheme
    return f"{esquema}://{host}".rstrip("/")


def _limpiar_ficheros(settings: Settings, personaje: Personaje) -> None:
    """Retira retrato y vídeo del personaje borrado sin salir de `data/media`."""

    for ref in (personaje.retrato_ref, personaje.video_ref):
        if not ref:
            continue
        ruta = confinada(settings.media_dir, ref, con_prefijo=True)
        if ruta is None:
            logger.warning("media_fuera_de_media_dir", extra={"ref": ref})
            continue
        ruta.unlink(missing_ok=True)
