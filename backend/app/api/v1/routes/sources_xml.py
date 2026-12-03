"""Capa XML por API: /sources/xml y el catálogo Q1–Q6 (contrato §3, §4.4 y §4.6, #13).

La capa XML es la única de /sources que se escribe, y solo en sus seis campos
documentales: nombre, alias y casa son claves copiadas de PostgreSQL y se rechazan con
XML_FIELD_READ_ONLY. Cada escritura recalcula en la misma petición la proyección `vivo`
de PostgreSQL: primero se actualiza la fila sin confirmar, luego se escribe BaseX y solo
si BaseX acepta se confirma la fila; si BaseX falla, la fila se revierte.
"""

import logging
from collections.abc import Callable
from typing import Annotated

from fastapi import APIRouter, Depends, Path, Response, status

from app.api.deps import get_conexion_opcional, get_xml_service_requerido
from app.core.errors import PersistenceIncompleteError
from app.core.security import get_current_client
from app.models.documento import (
    AltaDocumental,
    ClaveDocumento,
    ConsultaXml,
    EdicionDocumental,
    ResultadoConsulta,
    VistaDocumento,
)
from app.models.errors import ErrorResponse
from app.repositories.conexion import Conexion
from app.repositories.postgres import RepositorioPostgres
from app.services.xml import ProyeccionVivo, ServicioXml

logger = logging.getLogger("anuario.sources.xml")

router = APIRouter(
    prefix="/sources/xml",
    tags=["capa xml"],
    dependencies=[Depends(get_current_client)],
)

SlugPath = Annotated[
    str,
    Path(min_length=1, max_length=120, pattern=r"^[a-z0-9]+(?:-[a-z0-9]+)*$"),
]
Xml = Annotated[ServicioXml, Depends(get_xml_service_requerido)]
ConexionOpcional = Annotated[Conexion | None, Depends(get_conexion_opcional)]

_COMUNES: dict[int | str, dict[str, object]] = {
    401: {"model": ErrorResponse, "description": "Token ausente o inválido"},
    503: {"model": ErrorResponse, "description": "BaseX no está disponible"},
}
_ESCRITURA: dict[int | str, dict[str, object]] = {
    **_COMUNES,
    400: {"model": ErrorResponse, "description": "Cuerpo o parámetros no válidos"},
    404: {"model": ErrorResponse, "description": "El personaje no tiene ficha documental"},
    409: {
        "model": ErrorResponse,
        "description": "XML_FIELD_READ_ONLY: nombre, alias, casa u otra clave copiada",
    },
    422: {"model": ErrorResponse, "description": "XML_VALIDATION_FAILED: no valida el XSD"},
}


def _en_transaccion[T](
    conexion: Conexion | None, escribir: Callable[[ProyeccionVivo | None], T]
) -> T:
    """Ejecuta la escritura con la proyección `vivo` y confirma solo si todo fue bien."""

    proyeccion = RepositorioPostgres(conexion) if conexion is not None else None
    try:
        resultado = escribir(proyeccion)
    except Exception:
        if conexion is not None:
            conexion.rollback()
        raise
    if conexion is not None:
        conexion.commit()
    return resultado


@router.get(
    "/characters",
    response_model=list[ClaveDocumento],
    summary="Documentos de la colección anuario",
    description="(slug, colección, potterdb_id, ruta) de cada documento, por ruta.",
    responses=_COMUNES,
)
def listar_documentos(xml: Xml) -> list[ClaveDocumento]:
    """Claves de todos los documentos de la base, en orden de ruta."""

    return xml.claves()


@router.get(
    "/characters/{slug}",
    response_class=Response,
    summary="Documento XML de un personaje",
    description="El documento tal y como está guardado en BaseX, con la ruta en X-Ruta.",
    responses={
        **_COMUNES,
        200: {"content": {"application/xml": {}}, "description": "Documento del personaje"},
        404: {"model": ErrorResponse, "description": "El personaje no tiene ficha documental"},
    },
)
def ver_documento(slug: SlugPath, xml: Xml) -> Response:
    """Devuelve el XML tal cual y su ruta en la cabecera `X-Ruta`."""

    ruta, documento = xml.crudo(slug)
    return Response(content=documento, media_type="application/xml", headers={"X-Ruta": ruta})


@router.post(
    "/characters",
    status_code=status.HTTP_201_CREATED,
    response_model=VistaDocumento,
    summary="Crea la ficha documental de un personaje",
    description=(
        "Para un personaje vivo de PostgreSQL que aún no tiene documento. Nombre, alias, "
        "casa y potterdb_id se copian de su fila; los campos de fuente enviados se marcan."
    ),
    responses={
        **_ESCRITURA,
        409: {
            "model": ErrorResponse,
            "description": ("Ya tiene ficha, campo de solo lectura o PostgreSQL sin configurar"),
        },
    },
)
def crear_documento(
    alta: AltaDocumental,
    response: Response,
    xml: Xml,
    conexion: ConexionOpcional,
) -> VistaDocumento:
    """Copia la identidad de PostgreSQL y crea el documento con los campos enviados."""

    if conexion is None:
        raise PersistenceIncompleteError("Crear una ficha necesita la identidad de PostgreSQL")
    identidad = RepositorioPostgres(conexion).detalle(alta.slug)
    vista = _en_transaccion(conexion, lambda p: xml.crear(alta, identidad, p))
    response.headers["Location"] = f"/api/v1/sources/xml/characters/{vista.slug}"
    return vista


@router.put(
    "/characters/{slug}",
    response_model=VistaDocumento,
    summary="Modifica los campos documentales de un personaje",
    description=(
        "Acepta resena, nacimiento, muerte, familia, puestos y titulos (PUT parcial). Cada "
        "campo de fuente escrito queda marcado en control en la misma actualización; la "
        "reseña no se marca. Cambiar la muerte recalcula `vivo` en PostgreSQL."
    ),
    responses=_ESCRITURA,
)
def editar_documento(
    slug: SlugPath,
    edicion: EdicionDocumental,
    xml: Xml,
    conexion: ConexionOpcional,
) -> VistaDocumento:
    """PUT parcial de los seis campos documentales, con `vivo` recalculado en la transacción."""

    return _en_transaccion(conexion, lambda p: xml.editar(slug, edicion, p))


@router.delete(
    "/characters/{slug}",
    status_code=status.HTTP_204_NO_CONTENT,
    summary="Borra la ficha documental (Q6)",
    description=(
        "Retira el documento de BaseX y comprueba que ya no está. La fila de PostgreSQL no "
        "se toca, salvo `vivo`, que vuelve a desconocido si se derivaba de la muerte."
    ),
    responses={
        **_COMUNES,
        204: {"description": "Documento borrado"},
        404: {"model": ErrorResponse, "description": "El personaje no tiene ficha documental"},
    },
)
def borrar_documento(slug: SlugPath, xml: Xml, conexion: ConexionOpcional) -> Response:
    """Retira el documento de BaseX (Q6); la fila de PostgreSQL se queda como está."""

    _en_transaccion(conexion, lambda p: xml.retirar(slug, p))
    return Response(status_code=status.HTTP_204_NO_CONTENT)


@router.post(
    "/query",
    response_model=ResultadoConsulta,
    summary="Ejecuta una consulta del catálogo Q1–Q6",
    description=(
        "Nunca XQuery libre: {query, variables}. Q1 casa · Q2 texto · Q3 sin parámetros · "
        "Q4 slug, campo y valor (listas como array JSON o separadas por «|») · Q5 slug · "
        "Q6 slug. Fuera del catálogo, sin parámetros o con parámetros de más: "
        "400 QUERY_NOT_ALLOWED."
    ),
    responses=_ESCRITURA,
)
def consultar(consulta: ConsultaXml, xml: Xml, conexion: ConexionOpcional) -> ResultadoConsulta:
    """Ejecuta Q1–Q6 con sus variables; nunca se acepta XQuery libre."""

    return _en_transaccion(conexion, lambda p: xml.consultar(consulta, p))
