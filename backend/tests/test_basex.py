"""RepositorioBaseX con transporte simulado y ServicioXml (carga de narrativa, §4.2.2)."""

import json
import xml.etree.ElementTree as ET
from datetime import UTC, datetime
from typing import Any
from uuid import UUID

import httpx
import pytest

from app.core.config import Settings
from app.core.errors import (
    BaseXUnavailableError,
    CharacterNotFoundError,
    XmlUpdateFailedError,
    XmlValidationFailedError,
)
from app.models.documento import CampoControl
from app.repositories.basex import (
    REST_NS,
    RepositorioBaseX,
    crear_repositorio_basex,
    cuerpo_consulta,
)
from app.repositories.xml_documento import a_xml, desde_xml
from app.services.xml import FuenteBaseX, ServicioXml, ficha_desde_potterdb
from tests.basex_falso import FIXTURE, XSD_TEXTO, BaseXFalso, repo_con

AHORA = datetime(2026, 11, 27, 8, 0, tzinfo=UTC)


@pytest.fixture
def falso() -> BaseXFalso:
    return BaseXFalso()


@pytest.fixture
def repo(falso: BaseXFalso) -> RepositorioBaseX:
    cliente = httpx.Client(base_url="http://basex:8984", transport=httpx.MockTransport(falso))
    return RepositorioBaseX(cliente, XSD_TEXTO)


@pytest.fixture
def servicio(repo: RepositorioBaseX) -> ServicioXml:
    return ServicioXml(repo)


def _fichas() -> list[Any]:
    datos = json.loads(FIXTURE.read_text(encoding="utf-8"))["data"]
    return [ficha_desde_potterdb(p) for p in datos]


def _ficha(slug: str) -> Any:
    return next(f for f in _fichas() if f is not None and f.slug == slug)


def test_mover_cambia_la_coleccion_sin_tocar_el_documento(
    servicio: ServicioXml, falso: BaseXFalso
) -> None:
    servicio.cargar_narrativa(_ficha("harry-potter"), ahora=AHORA)
    assert "gryffindor/harry-potter.xml" in falso.docs

    assert servicio.mover("harry-potter", "Slytherin") is True

    assert "gryffindor/harry-potter.xml" not in falso.docs
    assert "slytherin/harry-potter.xml" in falso.docs
    assert servicio.documento("harry-potter")[0] == "slytherin"
    assert servicio.mover("harry-potter", "Slytherin") is False


def test_mover_manda_a_sin_casa_y_no_inventa_documentos(
    servicio: ServicioXml, falso: BaseXFalso
) -> None:
    servicio.cargar_narrativa(_ficha("harry-potter"), ahora=AHORA)

    assert servicio.mover("harry-potter", None) is True
    assert "sin-casa/harry-potter.xml" in falso.docs
    assert servicio.mover("nadie", "Gryffindor") is False
    assert len(falso.docs) == 1


# --- Limpieza de PotterDB -------------------------------------------------------------


def test_ficha_desde_potterdb_limpia_y_descarta() -> None:
    fichas = _fichas()
    harry, dumbledore, luna, ollivander, sin_nombre = fichas
    assert harry is not None and luna is not None and ollivander is not None
    assert dumbledore is not None
    assert harry.alias == ["The Boy Who Lived", "The Chosen One"]
    assert harry.potterdb_id == "9e3f7ce4-b9a7-4244-b709-dae5c1f1d4a8"
    assert harry.muerte is None
    assert luna.muerte is None  # "" → NULL, nunca «null»
    assert ollivander.casa is None and ollivander.familia == []
    assert sin_nombre is None
    assert ficha_desde_potterdb({"attributes": {"name": "X"}}) is None
    assert ficha_desde_potterdb({}) is None


# --- Carga de narrativa ---------------------------------------------------------------


def test_alta_en_la_coleccion_de_su_casa(servicio: ServicioXml, falso: BaseXFalso) -> None:
    resultado = servicio.cargar_narrativa(_ficha("harry-potter"), AHORA)

    assert resultado.accion == "alta"
    assert resultado.coleccion == "gryffindor"
    assert resultado.vivo is None
    assert list(falso.docs) == ["gryffindor/harry-potter.xml"]
    documento = desde_xml(falso.docs["gryffindor/harry-potter.xml"])
    assert documento.familia == ["James Potter (father)", "Lily J. Potter (mother)"]
    assert documento.control == [] and documento.resena is None


def test_sin_casa_y_muerte_derivan_coleccion_y_vivo(servicio: ServicioXml) -> None:
    assert servicio.cargar_narrativa(_ficha("garrick-ollivander")).coleccion == "sin-casa"
    assert servicio.cargar_narrativa(_ficha("albus-dumbledore")).vivo is False


def test_repetir_sin_cambios_no_escribe(servicio: ServicioXml, falso: BaseXFalso) -> None:
    servicio.cargar_narrativa(_ficha("luna-lovegood"), AHORA)
    escrituras = sum("db:put" in c for c in falso.consultas)

    otra = _ficha("luna-lovegood").model_copy(
        update={"import_id": UUID("aaaaaaaa-aaaa-4aaa-8aaa-aaaaaaaaaaaa")}
    )
    resultado = servicio.cargar_narrativa(otra)

    assert resultado.accion == "sin_cambios"
    assert sum("db:put" in c for c in falso.consultas) == escrituras


def test_reimportar_conserva_resena_y_campos_marcados(
    servicio: ServicioXml, falso: BaseXFalso
) -> None:
    servicio.cargar_narrativa(_ficha("harry-potter"), AHORA)
    ruta = "gryffindor/harry-potter.xml"
    local = desde_xml(falso.docs[ruta]).model_copy(
        update={
            "familia": ["Ginny Potter (wife)"],
            "resena": "Editada desde el escritorio",
            "control": [CampoControl(nombre="familia", actualizado_en=AHORA)],
        }
    )
    falso.docs[ruta] = a_xml(local)

    fuente = _ficha("harry-potter").model_copy(
        update={"puestos": ["Auror"], "familia": ["James Potter (father)"]}
    )
    resultado = servicio.cargar_narrativa(fuente)

    assert resultado.accion == "actualizacion"
    assert resultado.conservados_por_edicion == ["familia"]
    final = desde_xml(falso.docs[ruta])
    assert final.familia == ["Ginny Potter (wife)"]  # marcado: se conserva
    assert final.puestos == ["Auror"]  # sin marca: manda la fuente
    assert final.resena == "Editada desde el escritorio"  # siempre local
    assert [c.nombre for c in final.control] == ["familia"]


def test_marcado_sin_diferencia_no_cuenta_como_conservado(
    servicio: ServicioXml, falso: BaseXFalso
) -> None:
    servicio.cargar_narrativa(_ficha("harry-potter"), AHORA)
    ruta = "gryffindor/harry-potter.xml"
    marcado = desde_xml(falso.docs[ruta]).model_copy(
        update={"control": [CampoControl(nombre="familia", actualizado_en=AHORA)]}
    )
    falso.docs[ruta] = a_xml(marcado)
    assert servicio.cargar_narrativa(_ficha("harry-potter")).conservados_por_edicion == []


def test_cambio_de_casa_mueve_el_documento(servicio: ServicioXml, falso: BaseXFalso) -> None:
    servicio.cargar_narrativa(_ficha("harry-potter"), AHORA)
    import_id = desde_xml(falso.docs["gryffindor/harry-potter.xml"]).import_id

    resultado = servicio.cargar_narrativa(
        _ficha("harry-potter").model_copy(update={"casa": "Slytherin"})
    )

    assert resultado.movido_desde == "gryffindor"
    assert resultado.accion == "actualizacion"
    assert list(falso.docs) == ["slytherin/harry-potter.xml"]
    assert desde_xml(falso.docs["slytherin/harry-potter.xml"]).import_id == import_id


def test_documento_invalido_no_se_guarda(servicio: ServicioXml, falso: BaseXFalso) -> None:
    mala = _ficha("harry-potter").model_copy(update={"alias": ["Harry", "Harry"]})
    with pytest.raises(XmlValidationFailedError, match="línea 1, columna 2"):
        servicio.cargar_narrativa(mala)
    assert falso.docs == {}


def test_documento_y_traza(servicio: ServicioXml) -> None:
    with pytest.raises(CharacterNotFoundError):
        servicio.documento("harry-potter")
    assert servicio.traza("harry-potter").presente is False

    servicio.cargar_narrativa(_ficha("harry-potter"), AHORA)
    coleccion, documento = servicio.documento("harry-potter")
    assert coleccion == "gryffindor" and documento.nombre == "Harry James Potter"
    traza = servicio.traza("harry-potter")
    assert traza.capa == "basex" and traza.presente is True
    assert traza.checksum is not None and traza.checksum.startswith("sha256:")
    assert traza.tamano is not None and traza.tamano > 100


# --- Repositorio ----------------------------------------------------------------------


def test_claves_documentos_y_borrado(servicio: ServicioXml, repo: RepositorioBaseX) -> None:
    for slug in ("harry-potter", "luna-lovegood", "garrick-ollivander"):
        servicio.cargar_narrativa(_ficha(slug), AHORA)

    claves = repo.claves()
    assert [(c.coleccion, c.slug) for c in claves] == [
        ("gryffindor", "harry-potter"),
        ("ravenclaw", "luna-lovegood"),
        ("sin-casa", "garrick-ollivander"),
    ]
    assert claves[0].potterdb_id == "9e3f7ce4-b9a7-4244-b709-dae5c1f1d4a8"

    entradas = list(FuenteBaseX(repo).entradas())
    assert [e.ruta for e in entradas] == [
        "xml/gryffindor/harry-potter.xml",
        "xml/ravenclaw/luna-lovegood.xml",
        "xml/sin-casa/garrick-ollivander.xml",
    ]
    assert b"Luna Lovegood" in b"".join(entradas[1].bloques())

    assert repo.borrar("luna-lovegood") == 1
    assert repo.borrar("luna-lovegood") == 0


def test_validar_q5(repo: RepositorioBaseX) -> None:
    repo.validar(
        "<personaje slug='x' actualizado-en='2026-11-27T08:00:00Z'>"
        "<nombre>X</nombre><control/></personaje>"
    )
    with pytest.raises(XmlValidationFailedError):
        repo.validar("<personaje slug='x'/>")


def test_base_se_asegura_una_sola_vez(repo: RepositorioBaseX, falso: BaseXFalso) -> None:
    repo.buscar("a")
    repo.buscar("b")
    assert sum("db:create" in c for c in falso.consultas) == 1


def test_variables_escapadas_y_sin_concatenar() -> None:
    cuerpo = cuerpo_consulta("declare variable $slug external; $slug", {"slug": "a'\"<&>b"})
    raiz = ET.fromstring(cuerpo)
    variable = raiz.find(f"{{{REST_NS}}}variable")
    assert variable is not None and variable.get("value") == "a'\"<&>b"
    assert b"a'" not in (raiz.findtext(f"{{{REST_NS}}}text") or "").encode()


@pytest.mark.parametrize(
    ("respuesta", "error"),
    [
        (httpx.Response(401), BaseXUnavailableError),
        (httpx.Response(503), BaseXUnavailableError),
        (httpx.Response(400, text="[XPST0003] Stopped at line 1"), XmlUpdateFailedError),
    ],
)
def test_errores_http(respuesta: httpx.Response, error: type[Exception]) -> None:
    repo = repo_con(lambda _p: respuesta)
    with pytest.raises(error):
        repo.consultar("1")
    assert repo.disponible() is False


def test_sin_conexion_da_basex_unavailable() -> None:
    def caida(peticion: httpx.Request) -> httpx.Response:
        raise httpx.ConnectError("refused", request=peticion)

    repo = repo_con(caida)
    with pytest.raises(BaseXUnavailableError) as info:
        repo.buscar("harry-potter")
    assert info.value.status_code == 503
    assert repo.disponible() is False


def test_disponible(repo: RepositorioBaseX) -> None:
    assert repo.disponible() is True


def test_informe_ilegible_o_sin_mensaje() -> None:
    repo = repo_con(
        lambda _p: httpx.Response(200, text="<report><status>invalid</status></report>")
    )
    with pytest.raises(XmlValidationFailedError, match="documento no válido"):
        repo.validar("<x/>")
    repo = repo_con(lambda _p: httpx.Response(200, text="no es xml"))
    with pytest.raises(XmlValidationFailedError, match="ilegible"):
        repo.validar("<x/>")


def test_crear_repositorio_segun_configuracion() -> None:
    assert crear_repositorio_basex(Settings()) is None
    repo = crear_repositorio_basex(Settings(basex_password="secreto", basex_url="http://bx:1"))
    assert isinstance(repo, RepositorioBaseX)
