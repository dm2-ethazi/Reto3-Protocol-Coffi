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
from datetime import UTC, datetime
from pathlib import Path
from typing import Any, Final

import httpx

from app.core.config import Settings
from app.core.errors import (
    BaseXUnavailableError,
    XmlUpdateFailedError,
    XmlValidationFailedError,
)
from app.models.documento import ClaveDocumento
from app.repositories.xml_documento import sin_dtd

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


# --- Catálogo Q1–Q6 de §4.4 (#13) ------------------------------------------------------
# El cliente solo elige el identificador y pasa variables; estas son las únicas XQuery que
# llegan a BaseX desde /sources/xml/query. Las colecciones son la ruta: Q1 y Q3 recorren
# collection('anuario/' || $casa) y nunca miran un campo «casa» dentro del documento.

_Q1_CASA: Final[str] = """
declare variable $casa external;
json:serialize(array {
  for $p in collection('anuario/' || $casa)/personaje
  order by lower-case($p/nombre), string($p/@slug)
  return map {
    'slug': string($p/@slug),
    'nombre': string($p/nombre),
    'nacimiento': if ($p/nacimiento) then string($p/nacimiento) else (),
    'muerte': if ($p/muerte) then string($p/muerte) else ()
  }
})
"""

_Q2_BUSCAR: Final[str] = """
declare variable $texto external;
let $t := lower-case($texto)
return json:serialize(array {
  for $p in collection('anuario')/personaje
  let $en_nombre := contains(lower-case($p/nombre), $t)
  where $en_nombre or (some $a in $p/alias satisfies contains(lower-case($a), $t))
  order by lower-case($p/nombre), string($p/@slug)
  return map {
    'slug': string($p/@slug),
    'nombre': string($p/nombre),
    'casa': substring-before(db:path($p), '/'),
    'alias': array { $p/alias ! string() },
    'coincide_en': if ($en_nombre) then 'nombre' else 'alias'
  }
})
"""

_Q3_RECUENTO: Final[str] = """
json:serialize(array {
  for $c in ('gryffindor', 'hufflepuff', 'ravenclaw', 'slytherin', 'sin-casa')
  return map { 'casa': $c, 'total': count(collection('anuario/' || $c)/personaje) }
})
"""

# Q4: el campo se cambia con `replace value of node` (o se crea/retira el nodo si antes
# no existía o queda vacío), su marca se escribe en control y el resultado se valida con
# el XSD antes de guardarse, todo en la misma actualización: o se aplica entero o nada.
_Q4_MODIFICAR: Final[str] = """
declare variable $xsd external;
declare variable $slug external;
declare variable $campo external;
declare variable $valor external;
declare variable $valores external;
declare variable $ahora external;
declare variable $marcar external;
declare variable $orden := ('nombre', 'alias', 'nacimiento', 'muerte', 'familia', 'puestos',
                            'titulos', 'resena', 'control');
declare variable $hijos := map { 'familia': 'miembro', 'puestos': 'puesto', 'titulos': 'titulo' };
let $p := (collection('anuario')/personaje[@slug = $slug])[1]
return if (empty($p)) then update:output('') else
  let $ruta := db:path($p)
  let $posicion := index-of($orden, $campo)
  let $es_lista := map:contains($hijos, $campo)
  let $nuevo :=
    if ($es_lista) then (
      let $items := parse-json($valores)?*
      return if (empty($items)) then ()
             else element { $campo } { $items ! element { $hijos($campo) } { . } }
    )
    else if ($valor = '') then ()
    else element { $campo } { $valor }
  let $copia := copy $c := $p modify (
    replace value of node $c/@actualizado-en with $ahora,
    let $actual := $c/*[name() = $campo]
    return if (exists($actual) and exists($nuevo) and not($es_lista))
      then replace value of node $actual with $valor
      else (
        delete node $actual,
        if (exists($nuevo))
        then insert node $nuevo before $c/*[index-of($orden, name()) > $posicion][1]
        else ()
      ),
    if ($marcar = 'true') then (
      delete node $c/control/campo[@nombre = $campo],
      insert node <campo nombre="{ $campo }" editado="true" actualizado_en="{ $ahora }"/>
        into $c/control
    ) else ()
  ) return $c
  let $informe := validate:xsd-report($copia, parse-xml($xsd))
  return if ($informe/status = 'valid') then (
    db:put('anuario', $copia, $ruta),
    update:output(json:serialize(map { 'ruta': $ruta, 'informe': serialize($informe) }))
  ) else update:output(json:serialize(map { 'ruta': $ruta, 'informe': serialize($informe) }))
"""

_Q5_VALIDAR: Final[str] = """
declare variable $xsd external;
declare variable $slug external;
let $p := (collection('anuario')/personaje[@slug = $slug])[1]
return if (empty($p)) then '' else serialize(validate:xsd-report($p, parse-xml($xsd)))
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
        raiz = ET.fromstring(sin_dtd(informe))
    except ET.ParseError:
        return "informe de validación ilegible"
    mensaje = raiz.find("message")
    if mensaje is None:
        return "documento no válido"
    linea, columna = mensaje.get("line", "?"), mensaje.get("column", "?")
    return f"línea {linea}, columna {columna}: {(mensaje.text or '').strip()}"


def _errores(informe: str) -> list[str]:
    """Todos los mensajes de un informe de validate:xsd-report, con línea y columna."""

    try:
        raiz = ET.fromstring(sin_dtd(informe))
    except ET.ParseError:
        return ["informe de validación ilegible"]
    if (raiz.findtext("status") or "").strip() == "valid":
        return []
    mensajes = [
        f"línea {m.get('line', '?')}, columna {m.get('column', '?')}: {(m.text or '').strip()}"
        for m in raiz.findall("message")
    ]
    return mensajes or ["documento no válido"]


def _lista_json(crudo: str) -> list[dict[str, Any]]:
    """JSON de BaseX → lista de diccionarios, tolerando respuesta vacía o sucia."""

    datos = json.loads(crudo or "[]")
    return [dict(fila) for fila in datos if isinstance(fila, dict)]


class RepositorioBaseX:
    """Acceso a la base `anuario`: un documento por personaje en <casa>/<slug>.xml."""

    def __init__(self, cliente: httpx.Client, xsd: str) -> None:
        """Guarda cliente y XSD; la base se asegura en la primera consulta, no aquí."""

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
        """True si BaseX responde a la consulta más simple; nunca lanza excepción."""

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

        informe = self.consultar(_VALIDAR, {"xsd": self._xsd, "doc": sin_dtd(documento)})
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
            {"xsd": self._xsd, "doc": sin_dtd(documento), "ruta": ruta, "anterior": anterior or ""},
        )
        if "<status>valid</status>" not in informe:
            raise XmlValidationFailedError(f"El XML no valida: {_primer_error(informe)}")

    # --- Catálogo Q1–Q6 (#13) ------------------------------------------------------

    def q1_casa(self, coleccion: str) -> list[dict[str, Any]]:
        """Q1: personajes de una colección, ordenados por nombre."""

        self.asegurar_base()
        return _lista_json(self.consultar(_Q1_CASA, {"casa": coleccion}))

    def q2_buscar(self, texto: str) -> list[dict[str, Any]]:
        """Q2: nombre o alias que contienen el texto, sin distinguir mayúsculas."""

        self.asegurar_base()
        return _lista_json(self.consultar(_Q2_BUSCAR, {"texto": texto}))

    def q3_recuento(self) -> list[dict[str, Any]]:
        """Q3: número de documentos de cada colección (las cuatro casas y sin-casa)."""

        self.asegurar_base()
        return _lista_json(self.consultar(_Q3_RECUENTO))

    def q4_modificar(
        self,
        slug: str,
        campo: str,
        valor: str | list[str] | None,
        *,
        marcar: bool,
        ahora: datetime,
    ) -> str | None:
        """Q4: cambia un campo documental y su marca en una sola actualización validada.

        Devuelve la ruta del documento, o None si el slug no tiene ficha. Una lista vacía
        o un texto vacío retiran el nodo, igual que hace `a_xml` con los valores nulos.
        """

        self.asegurar_base()
        es_lista = isinstance(valor, list)
        crudo = self.consultar(
            _Q4_MODIFICAR,
            {
                "xsd": self._xsd,
                "slug": slug,
                "campo": campo,
                "valor": "" if es_lista or valor is None else str(valor),
                "valores": json.dumps(valor if es_lista else [], ensure_ascii=False),
                "ahora": ahora.astimezone(UTC).isoformat().replace("+00:00", "Z"),
                "marcar": "true" if marcar else "false",
            },
        ).strip()
        if not crudo:
            return None
        datos = json.loads(crudo)
        informe = str(datos["informe"])
        if "<status>valid</status>" not in informe:
            raise XmlValidationFailedError(f"El XML no valida: {_primer_error(informe)}")
        return str(datos["ruta"])

    def q5_validar(self, slug: str) -> list[str] | None:
        """Q5: aplica el XSD al documento guardado; lista de errores (vacía si valida)."""

        self.asegurar_base()
        informe = self.consultar(_Q5_VALIDAR, {"xsd": self._xsd, "slug": slug}).strip()
        if not informe:
            return None
        return _errores(informe)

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
