"""XML del documento, XSD (T-06) y limpieza de la narrativa."""

from datetime import UTC, datetime
from pathlib import Path
from uuid import UUID

import pytest
from lxml import etree

from app.core.errors import HouseNotFoundError, XmlValidationFailedError
from app.models.documento import CampoControl, DocumentoPersonaje, EdicionDocumental
from app.repositories.xml_documento import (
    a_xml,
    coleccion_de,
    desde_xml,
    limpiar_lista,
    limpiar_texto,
    ruta_documento,
)

XSD = etree.XMLSchema(etree.parse(str(Path(__file__).parents[1] / "schemas" / "anuario.xsd")))
AHORA = datetime(2026, 11, 27, 8, 0, tzinfo=UTC)


def _doc(**cambios: object) -> DocumentoPersonaje:
    base: dict[str, object] = {
        "slug": "harry-potter",
        "potterdb_id": "9e3f7ce4-b9a7-4244-b709-dae5c1f1d4a8",
        "import_id": UUID("12345678-1234-4234-8234-123456789abc"),
        "actualizado_en": AHORA,
        "nombre": "Harry James Potter",
        "alias": ["The Boy Who Lived", "The Chosen One"],
        "nacimiento": "31 July, 1980",
        "familia": ["James Potter (father)"],
        "puestos": ["Auror"],
        "titulos": ["The Chosen One"],
        "resena": "Buscador de Gryffindor.\nSegunda línea & <símbolos>.",
        "control": [CampoControl(nombre="familia", actualizado_en=AHORA)],
    }
    base.update(cambios)
    return DocumentoPersonaje.model_validate(base)


def _valida(xml: str) -> bool:
    return bool(XSD.validate(etree.fromstring(xml.encode())))


def test_ida_y_vuelta_y_valido_contra_el_xsd() -> None:
    documento = _doc()
    xml = a_xml(documento)

    assert _valida(xml), XSD.error_log
    assert desde_xml(xml) == documento
    assert 'actualizado-en="2026-11-27T08:00:00Z"' in xml
    assert '<campo nombre="familia" editado="true" actualizado_en="2026-11-27T08:00:00Z" />' in xml


def test_listas_se_recortan_a_su_tope() -> None:
    documento = _doc(
        alias=["Uno", "Dos", "Tres", "Cuatro"],
        familia=[f"Familiar {n}" for n in range(8)],
        puestos=[f"Puesto {n}" for n in range(6)],
    )

    assert documento.alias == ["Uno", "Dos", "Tres"]
    assert documento.familia == [f"Familiar {n}" for n in range(5)]
    assert documento.puestos == [f"Puesto {n}" for n in range(3)]
    assert _valida(a_xml(documento)), XSD.error_log


def test_edicion_documental_recorta_familia_y_puestos() -> None:
    edicion = EdicionDocumental(
        familia=[f"Familiar {n}" for n in range(7)],
        puestos=[f"Puesto {n}" for n in range(5)],
    )

    assert edicion.familia == [f"Familiar {n}" for n in range(5)]
    assert edicion.puestos == [f"Puesto {n}" for n in range(3)]
    assert EdicionDocumental(familia=None).familia is None


def test_documento_minimo_valido() -> None:
    minimo = DocumentoPersonaje(slug="x", actualizado_en=AHORA, nombre="X")
    xml = a_xml(minimo)
    assert _valida(xml), XSD.error_log
    assert xml.endswith("<control /></personaje>")
    assert desde_xml(xml) == minimo


@pytest.mark.parametrize(
    "cambio",
    [
        {"alias": ["Harry", "Harry"]},  # alias duplicado
        {"slug": "Harry_Potter"},  # slug con mayúsculas
        {"potterdb_id": "con espacios"},
        {"nombre": " con espacios "},
        {"familia": [""]},
        {"resena": "x" * 4001},
    ],
)
def test_t06_xsd_rechaza_documentos_invalidos(cambio: dict[str, object]) -> None:
    assert not _valida(a_xml(_doc(**cambio)))


def test_t06_xsd_rechaza_marca_de_campo_no_documental() -> None:
    xml = a_xml(_doc()).replace('nombre="familia"', 'nombre="nombre"')
    assert not _valida(xml)
    repetida = a_xml(_doc()).replace(
        "</control>",
        '<campo nombre="familia" editado="false" '
        'actualizado_en="2026-11-27T08:00:00Z" /></control>',
    )
    assert not _valida(repetida)


def test_t06_xsd_rechaza_casa_como_campo() -> None:
    xml = a_xml(_doc()).replace("<nombre>", "<casa>Gryffindor</casa><nombre>")
    assert not _valida(xml)


def test_colecciones() -> None:
    assert coleccion_de("Gryffindor") == "gryffindor"
    assert coleccion_de(" slytherin ") == "slytherin"
    assert coleccion_de(None) == "sin-casa"
    assert coleccion_de("") == "sin-casa"
    with pytest.raises(HouseNotFoundError):
        coleccion_de("Durmstrang")
    with pytest.raises(HouseNotFoundError):
        coleccion_de("sin-casa")


def test_rutas_de_documento() -> None:
    assert ruta_documento("ravenclaw", "luna-lovegood") == "ravenclaw/luna-lovegood.xml"
    with pytest.raises(HouseNotFoundError):
        ruta_documento("../etc", "x")
    with pytest.raises(XmlValidationFailedError):
        ruta_documento("ravenclaw", "../luna")


def test_desde_xml_rechaza_basura() -> None:
    with pytest.raises(XmlValidationFailedError, match="mal formado"):
        desde_xml("<personaje")
    with pytest.raises(XmlValidationFailedError, match="raíz"):
        desde_xml("<otro/>")


def test_limpieza() -> None:
    assert limpiar_texto(None) is None
    assert limpiar_texto("   ") is None
    assert limpiar_texto("  Café  ") == "Café"
    assert limpiar_texto("dos   espacios\n y salto") == "dos espacios y salto"
    assert limpiar_lista(None) == []
    assert limpiar_lista("solo") == ["solo"]
    assert limpiar_lista(["a", " a ", None, "", "b"]) == ["a", "b"]
