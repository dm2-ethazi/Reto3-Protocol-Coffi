"""Traducción entre `DocumentoPersonaje` y su XML (contrato §4.4).

Puro: sin red ni BaseX. El orden de los elementos es el del XSD y las listas vacías
o los campos nulos se omiten, de modo que el mismo modelo produce siempre los mismos
bytes y la comparación de «sin cambios» es estable.
"""

import re
import unicodedata
import xml.etree.ElementTree as ET
from datetime import datetime
from typing import Final
from uuid import UUID

from app.core.errors import HouseNotFoundError, XmlValidationFailedError
from app.models.documento import CampoControl, DocumentoPersonaje

COLECCION_SIN_CASA: Final[str] = "sin-casa"
COLECCIONES: Final[tuple[str, ...]] = (
    "gryffindor",
    "hufflepuff",
    "ravenclaw",
    "slytherin",
    COLECCION_SIN_CASA,
)
PATRON_SLUG: Final[re.Pattern[str]] = re.compile(r"^[a-z0-9]+(?:-[a-z0-9]+)*$")

_LISTAS: Final[tuple[tuple[str, str], ...]] = (
    ("familia", "miembro"),
    ("puestos", "puesto"),
    ("titulos", "titulo"),
)


def coleccion_de(casa: str | None) -> str:
    """Colección de BaseX para una casa de PostgreSQL ('Gryffindor' → 'gryffindor')."""

    if casa is None or not casa.strip():
        return COLECCION_SIN_CASA
    coleccion = casa.strip().lower()
    if coleccion not in COLECCIONES or coleccion == COLECCION_SIN_CASA:
        raise HouseNotFoundError(f"Casa desconocida: {casa!r}")
    return coleccion


def ruta_documento(coleccion: str, slug: str) -> str:
    """Ruta dentro de la base `anuario`; solo con colecciones y slugs validados."""

    if coleccion not in COLECCIONES:
        raise HouseNotFoundError(f"Colección desconocida: {coleccion!r}")
    if not PATRON_SLUG.fullmatch(slug) or len(slug) > 120:
        raise XmlValidationFailedError(f"Slug no válido: {slug!r}")
    return f"{coleccion}/{slug}.xml"


def _fecha(valor: datetime) -> str:
    """Fecha ISO 8601 con sufijo `Z`, que es la forma que describe el XSD."""

    return valor.isoformat().replace("+00:00", "Z")


def _texto(padre: ET.Element, etiqueta: str, valor: str | None) -> None:
    """Añade el elemento solo si hay valor: el XML no lleva nodos vacíos."""

    if valor is not None:
        ET.SubElement(padre, etiqueta).text = valor


def a_xml(documento: DocumentoPersonaje) -> str:
    """Serializa el documento en el orden del XSD."""

    raiz = ET.Element("personaje", {"slug": documento.slug})
    if documento.potterdb_id is not None:
        raiz.set("potterdb-id", documento.potterdb_id)
    if documento.import_id is not None:
        raiz.set("import-id", str(documento.import_id))
    raiz.set("actualizado-en", _fecha(documento.actualizado_en))

    _texto(raiz, "nombre", documento.nombre)
    for alias in documento.alias:
        _texto(raiz, "alias", alias)
    _texto(raiz, "nacimiento", documento.nacimiento)
    _texto(raiz, "muerte", documento.muerte)
    for lista, item in _LISTAS:
        valores: list[str] = getattr(documento, lista)
        if valores:
            contenedor = ET.SubElement(raiz, lista)
            for valor in valores:
                _texto(contenedor, item, valor)
    _texto(raiz, "resena", documento.resena)
    control = ET.SubElement(raiz, "control")
    for campo in sorted(documento.control, key=lambda c: c.nombre):
        ET.SubElement(
            control,
            "campo",
            {
                "nombre": campo.nombre,
                "editado": "true" if campo.editado else "false",
                "actualizado_en": _fecha(campo.actualizado_en),
            },
        )
    return ET.tostring(raiz, encoding="unicode")


def sin_dtd(texto: str) -> str:
    """Rechaza declaraciones de entidades antes de cualquier análisis local o remoto."""
    if "<!DOCTYPE" in texto or "<!ENTITY" in texto or "\x00" in texto:
        raise XmlValidationFailedError("No se admiten DTD ni entidades XML")
    return texto


def desde_xml(texto: str) -> DocumentoPersonaje:
    """Interpreta un documento ya validado por BaseX (o por las pruebas con el XSD)."""

    try:
        raiz = ET.fromstring(sin_dtd(texto))
    except ET.ParseError as exc:
        raise XmlValidationFailedError(f"XML mal formado: {exc}") from exc
    if raiz.tag != "personaje":
        raise XmlValidationFailedError("El elemento raíz debe ser personaje")

    def texto_de(etiqueta: str) -> str | None:
        """Texto del primer hijo con ese nombre, o `None` si no existe."""

        nodo = raiz.find(etiqueta)
        return nodo.text if nodo is not None and nodo.text is not None else None

    def lista_de(contenedor: str, item: str) -> list[str]:
        """Textos de los hijos `contenedor/item` (familia, puestos, títulos)."""

        return [n.text or "" for n in raiz.findall(f"{contenedor}/{item}")]

    import_id = raiz.get("import-id")
    return DocumentoPersonaje(
        slug=raiz.get("slug", ""),
        potterdb_id=raiz.get("potterdb-id"),
        import_id=UUID(import_id) if import_id else None,
        actualizado_en=datetime.fromisoformat(raiz.get("actualizado-en", "")),
        nombre=texto_de("nombre") or "",
        alias=[n.text or "" for n in raiz.findall("alias")],
        nacimiento=texto_de("nacimiento"),
        muerte=texto_de("muerte"),
        familia=lista_de("familia", "miembro"),
        puestos=lista_de("puestos", "puesto"),
        titulos=lista_de("titulos", "titulo"),
        resena=texto_de("resena"),
        control=[
            CampoControl.model_validate(
                {
                    "nombre": campo.get("nombre"),
                    "editado": campo.get("editado") == "true",
                    "actualizado_en": campo.get("actualizado_en"),
                }
            )
            for campo in raiz.findall("control/campo")
        ],
    )


def limpiar_texto(valor: object) -> str | None:
    """NFC, trim y vacío → None; nunca el texto «null» (§4.2)."""

    if valor is None:
        return None
    texto = unicodedata.normalize("NFC", str(valor)).strip()
    texto = " ".join(texto.split())
    return texto or None


def limpiar_lista(valores: object) -> list[str]:
    """Lista limpia: sin nulos, sin vacíos y sin duplicados, en el orden original."""

    if not isinstance(valores, list):
        valores = [] if valores is None else [valores]
    vistos: dict[str, None] = {}
    for valor in valores:
        limpio = limpiar_texto(valor)
        if limpio is not None:
            vistos.setdefault(limpio, None)
    return list(vistos)
