"""Repositorio de BaseX 11 por su API REST (contrato §4.4, issue #12).

Toda la XQuery del backend vive aquí: los servicios llaman a métodos con nombre y
nunca componen consultas. Los valores viajan como variables externas (`declare
variable … external`), así que un slug o un documento jamás se concatenan en la
consulta. La validación XSD se hace en el servidor, en la misma consulta que escribe:
si el documento no valida no se guarda nada (Q5 de §4.4).
"""

import json
import logging
import xml.etree.ElementTree as ET
from collections.abc import Mapping
from pathlib import Path
from typing import Final

import httpx

from app.core.config import Settings
from app.core.errors import (
    BaseXUnavailableError,
    XmlUpdateFailedError,
    XmlValidationFailedError,
)
from app.models.documento import ClaveDocumento

logger = logging.getLogger("anuario.basex")

BASE: Final[str] = "anuario"
REST_NS: Final[str] = "http://basex.org/rest"
XSD_POR_DEFECTO: Final[Path] = Path(__file__).resolve().parents[2] / "schemas" / "anuario.xsd"

_ASEGURAR: Final[str] = """
if (db:exists('anuario')) then () else db:create('anuario')
"""

_BUSCAR: Final[str] = """
declare variable $slug external;
let $p := (collection('anuario')/personaje[@slug = $slug])[1]
return if (empty($p)) then ''
       else json:serialize(map { 'ruta': db:path($p), 'xml': serialize($p) })
"""

_GUARDAR: Final[str] = """
declare variable $xsd external;
declare variable $doc external;
declare variable $ruta external;
declare variable $anterior external;
let $d := parse-xml($doc)
let $informe := validate:xsd-report($d, parse-xml($xsd))
return if ($informe/status = 'valid') then (
  if ($anterior != '' and $anterior != $ruta) then db:delete('anuario', $anterior) else (),
  db:put('anuario', $d, $ruta),
  update:output(serialize($informe))
) else update:output(serialize($informe))
"""

_VALIDAR: Final[str] = """
declare variable $xsd external;
declare variable $doc external;
serialize(validate:xsd-report(parse-xml($doc), parse-xml($xsd)))
"""

_BORRAR: Final[str] = """
declare variable $slug external;
let $p := collection('anuario')/personaje[@slug = $slug]
return (
  for $x in $p return db:delete('anuario', db:path($x)),
  update:output(count($p))
)
"""

_CLAVES: Final[str] = """
json:serialize(array {
  for $p in collection('anuario')/personaje
  order by db:path($p)
  return map {
    'slug': string($p/@slug),
    'ruta': db:path($p),
    'potterdb_id': if ($p/@potterdb-id) then string($p/@potterdb-id) else ''
  }
})
"""

_DOCUMENTOS: Final[str] = """
json:serialize(array {
  for $p in collection('anuario')/personaje
  order by db:path($p)
  return map { 'ruta': db:path($p), 'xml': serialize($p) }
})
"""


def cuerpo_consulta(texto: str, variables: Mapping[str, str]) -> bytes:
    """Petición REST de BaseX con la consulta y sus variables externas, bien escapadas."""

    raiz = ET.Element(f"{{{REST_NS}}}query")
    ET.SubElement(raiz, f"{{{REST_NS}}}text").text = texto
    for nombre, valor in variables.items():
        ET.SubElement(raiz, f"{{{REST_NS}}}variable", {"name": nombre, "value": valor})
    ET.register_namespace("", REST_NS)
    cuerpo: bytes = ET.tostring(raiz, encoding="utf-8", xml_declaration=True)
    return cuerpo


def _primer_error(informe: str) -> str:
    """Primer mensaje del informe de validate:xsd-report, con línea y columna."""

    try:
        raiz = ET.fromstring(informe)
    except ET.ParseError:
        return "informe de validación ilegible"
    mensaje = raiz.find("message")
    if mensaje is None:
        return "documento no válido"
    linea, columna = mensaje.get("line", "?"), mensaje.get("column", "?")
    return f"línea {linea}, columna {columna}: {(mensaje.text or '').strip()}"


class RepositorioBaseX:
    """Acceso a la base `anuario`: un documento por personaje en <casa>/<slug>.xml."""

    def __init__(self, cliente: httpx.Client, xsd: str) -> None:
        self._cliente = cliente
        self._xsd = xsd
        self._asegurada = False

    def consultar(self, texto: str, variables: Mapping[str, str] | None = None) -> str:
        """Ejecuta una consulta del catálogo y devuelve el resultado serializado."""

        try:
            respuesta = self._cliente.post(
                "/rest",
                content=cuerpo_consulta(texto, variables or {}),
                headers={"Content-Type": "application/xml"},
            )
        except httpx.HTTPError as exc:
            logger.warning("basex_no_disponible", extra={"error": type(exc).__name__})
            raise BaseXUnavailableError() from exc
        if respuesta.status_code in (401, 403):
            logger.error("basex_credenciales", extra={"status": respuesta.status_code})
            raise BaseXUnavailableError("BaseX rechaza las credenciales configuradas")
        if respuesta.status_code >= 500:
            raise BaseXUnavailableError()
        if respuesta.status_code != 200:
            logger.error(
                "basex_consulta_fallida",
                extra={"status": respuesta.status_code, "detalle": respuesta.text[:300]},
            )
            raise XmlUpdateFailedError()
        return respuesta.text

    def disponible(self) -> bool:
        try:
            return self.consultar("1").strip() == "1"
        except (BaseXUnavailableError, XmlUpdateFailedError):
            return False

    def asegurar_base(self) -> None:
        """Crea la base `anuario` si no existe (idempotente)."""

        if not self._asegurada:
            self.consultar(_ASEGURAR)
            self._asegurada = True

    def buscar(self, slug: str) -> tuple[str, str] | None:
        """(ruta, xml) del documento del slug, en la colección en la que esté."""

        self.asegurar_base()
        crudo = self.consultar(_BUSCAR, {"slug": slug}).strip()
        if not crudo:
            return None
        datos = json.loads(crudo)
        return str(datos["ruta"]), str(datos["xml"])

    def validar(self, documento: str) -> None:
        """Q5: aplica anuario.xsd en el servidor sin guardar nada."""

        informe = self.consultar(_VALIDAR, {"xsd": self._xsd, "doc": documento})
        if "<status>valid</status>" not in informe:
            raise XmlValidationFailedError(f"El XML no valida: {_primer_error(informe)}")

    def guardar(self, ruta: str, documento: str, anterior: str | None = None) -> None:
        """Valida y escribe en una sola actualización; si cambia de ruta, mueve.

        Borrar la ruta anterior y escribir la nueva van en la misma consulta
        actualizadora de BaseX: o se aplican las dos o ninguna.
        """

        self.asegurar_base()
        informe = self.consultar(
            _GUARDAR,
            {"xsd": self._xsd, "doc": documento, "ruta": ruta, "anterior": anterior or ""},
        )
        if "<status>valid</status>" not in informe:
            raise XmlValidationFailedError(f"El XML no valida: {_primer_error(informe)}")

    def borrar(self, slug: str) -> int:
        """Q6: borra el documento del slug (en cualquier colección) y devuelve cuántos."""

        self.asegurar_base()
        return int(self.consultar(_BORRAR, {"slug": slug}).strip() or 0)

    def claves(self) -> list[ClaveDocumento]:
        """(slug, colección, potterdb_id) de cada documento, para verify y la traza."""

        self.asegurar_base()
        return [
            ClaveDocumento(
                slug=str(fila["slug"]),
                coleccion=str(fila["ruta"]).split("/", 1)[0],
                potterdb_id=str(fila["potterdb_id"]) or None,
                ruta=str(fila["ruta"]),
            )
            for fila in json.loads(self.consultar(_CLAVES))
        ]

    def documentos(self) -> list[tuple[str, str]]:
        """Todos los documentos como (ruta, xml); lo usa el snapshot ANR1."""

        self.asegurar_base()
        return [(str(f["ruta"]), str(f["xml"])) for f in json.loads(self.consultar(_DOCUMENTOS))]


def crear_repositorio_basex(settings: Settings) -> RepositorioBaseX | None:
    """Repositorio real si hay contraseña de BaseX en la configuración; si no, None."""

    if not settings.basex_password:
        return None
    cliente = httpx.Client(
        base_url=settings.basex_url,
        auth=(settings.basex_user, settings.basex_password.get_secret_value()),
        timeout=settings.basex_timeout_s,
    )
    xsd = XSD_POR_DEFECTO.read_text(encoding="utf-8")
    return RepositorioBaseX(cliente, xsd)
