"""Catálogo Q1–Q6 y escritura de la capa XML en ServicioXml (contrato §4.4 y §4.6, #13)."""

import json
from datetime import UTC, datetime
from typing import Any

import pytest

from app.core.errors import (
    CharacterNotFoundError,
    HouseNotFoundError,
    QueryNotAllowedError,
    SlugAlreadyExistsError,
    ValidationFailedError,
    XmlFieldReadOnlyError,
    XmlValidationFailedError,
)
from app.models.documento import AltaDocumental, ConsultaXml, EdicionDocumental
from app.models.personaje import Personaje
from app.repositories.xml_documento import desde_xml
from app.services.xml import ServicioXml, ficha_desde_potterdb, vivo_de
from tests.basex_falso import FIXTURE, BaseXFalso, repo_con

AHORA = datetime(2026, 12, 2, 8, 0, tzinfo=UTC)


class ProyeccionFalsa:
    """Doble de PostgreSQL para `vivo`: registra cada recálculo."""

    def __init__(self) -> None:
        self.llamadas: list[tuple[str, bool | None]] = []

    def actualizar_vivo(self, slug: str, vivo: bool | None) -> bool:
        self.llamadas.append((slug, vivo))
        return True


@pytest.fixture
def falso() -> BaseXFalso:
    return BaseXFalso()


@pytest.fixture
def servicio(falso: BaseXFalso) -> ServicioXml:
    servicio = ServicioXml(repo_con(falso))
    for recurso in json.loads(FIXTURE.read_text(encoding="utf-8"))["data"]:
        ficha = ficha_desde_potterdb(recurso)
        if ficha is not None:
            servicio.cargar_narrativa(ficha, ahora=AHORA)
    return servicio


def q(servicio: ServicioXml, query: str, proyeccion: Any = None, **variables: str) -> Any:
    return servicio.consultar(ConsultaXml(query=query, variables=variables), proyeccion, AHORA)


def doc(falso: BaseXFalso, slug: str) -> Any:
    ruta = next(r for r in falso.docs if r.endswith(f"/{slug}.xml"))
    return desde_xml(falso.docs[ruta])


# --- Q1, Q2 y Q3 --------------------------------------------------------------------------


def test_q1_por_casa_admite_nombre_de_postgresql_y_sin_casa(servicio: ServicioXml) -> None:
    r = q(servicio, "Q1", casa="Gryffindor")
    assert r.query == "Q1" and r.total == 2
    assert [f["slug"] for f in r.filas] == ["albus-dumbledore", "harry-potter"]
    assert [f["slug"] for f in q(servicio, "q1", casa="sin-casa").filas] == ["garrick-ollivander"]
    with pytest.raises(HouseNotFoundError):
        q(servicio, "Q1", casa="Durmstrang")


def test_q2_busca_en_nombre_y_alias_sin_mayusculas(servicio: ServicioXml) -> None:
    filas = q(servicio, "Q2", texto="LOONY").filas
    assert filas == [
        {
            "slug": "luna-lovegood",
            "nombre": "Luna Lovegood",
            "casa": "ravenclaw",
            "alias": ["Loony"],
            "coincide_en": "alias",
        }
    ]
    assert q(servicio, "Q2", texto="potter").filas[0]["coincide_en"] == "nombre"
    with pytest.raises(ValidationFailedError):
        q(servicio, "Q2", texto="x" * 121)


def test_q3_cuenta_las_cinco_colecciones(servicio: ServicioXml) -> None:
    recuento = {f["casa"]: f["total"] for f in q(servicio, "Q3").filas}
    assert recuento == {
        "gryffindor": 2,
        "hufflepuff": 0,
        "ravenclaw": 1,
        "slytherin": 0,
        "sin-casa": 1,
    }


# --- Q4: modificación persistente ----------------------------------------------------------


def test_q4_modifica_marca_y_relee(servicio: ServicioXml, falso: BaseXFalso) -> None:
    fila = q(servicio, "Q4", slug="harry-potter", campo="nacimiento", valor=" 31  July 1980 ")
    assert fila.filas == [
        {
            "slug": "harry-potter",
            "coleccion": "gryffindor",
            "campo": "nacimiento",
            "valor": "31 July 1980",
            "marcado": True,
        }
    ]
    assert doc(falso, "harry-potter").editados() == {"nacimiento"}


def test_q4_resena_no_se_marca_y_listas_aceptan_json_o_barras(
    servicio: ServicioXml, falso: BaseXFalso
) -> None:
    assert (
        q(servicio, "Q4", slug="harry-potter", campo="resena", valor="Buscador").filas[0]["marcado"]
        is False
    )
    fila = q(servicio, "Q4", slug="harry-potter", campo="familia", valor='["James", "Lily"]')
    assert fila.filas[0]["valor"] == ["James", "Lily"]
    fila = q(servicio, "Q4", slug="harry-potter", campo="puestos", valor="Auror | Auror|Jefe")
    assert fila.filas[0]["valor"] == ["Auror", "Jefe"]
    vacio = q(servicio, "Q4", slug="harry-potter", campo="titulos", valor="")
    assert vacio.filas[0]["valor"] == [] and vacio.filas[0]["marcado"] is True
    assert doc(falso, "harry-potter").resena == "Buscador"


@pytest.mark.parametrize("valor", ["[", "[1,", '["a"'])
def test_q4_rechaza_listas_mal_formadas(servicio: ServicioXml, valor: str) -> None:
    with pytest.raises(ValidationFailedError):
        q(servicio, "Q4", slug="harry-potter", campo="familia", valor=valor)


def test_q4_muerte_recalcula_vivo_antes_de_escribir(servicio: ServicioXml) -> None:
    proyeccion = ProyeccionFalsa()
    q(servicio, "Q4", proyeccion, slug="harry-potter", campo="muerte", valor="2 May 1998")
    q(servicio, "Q4", proyeccion, slug="harry-potter", campo="muerte", valor="")
    assert proyeccion.llamadas == [("harry-potter", False), ("harry-potter", None)]


def test_q4_campos_no_permitidos(servicio: ServicioXml) -> None:
    with pytest.raises(XmlFieldReadOnlyError):
        q(servicio, "Q4", slug="harry-potter", campo="nombre", valor="Harry")
    with pytest.raises(QueryNotAllowedError):
        q(servicio, "Q4", slug="harry-potter", campo="patronus", valor="ciervo")


def test_q4_invalido_no_se_guarda(servicio: ServicioXml, falso: BaseXFalso) -> None:
    antes = dict(falso.docs)
    with pytest.raises(XmlValidationFailedError):
        q(servicio, "Q4", slug="harry-potter", campo="resena", valor="x" * 4001)
    assert falso.docs == antes


def test_q4_y_q5_de_un_slug_sin_ficha(servicio: ServicioXml) -> None:
    proyeccion = ProyeccionFalsa()
    with pytest.raises(CharacterNotFoundError):
        q(servicio, "Q4", slug="nadie", campo="resena", valor="x")
    with pytest.raises(CharacterNotFoundError):
        q(servicio, "Q4", proyeccion, slug="nadie", campo="muerte", valor="x")
    with pytest.raises(CharacterNotFoundError):
        q(servicio, "Q5", slug="nadie")
    assert proyeccion.llamadas == []


# --- Q5 y Q6 -------------------------------------------------------------------------------


def test_q5_valida_en_el_servidor(servicio: ServicioXml, falso: BaseXFalso) -> None:
    assert q(servicio, "Q5", slug="harry-potter").filas == [
        {"slug": "harry-potter", "valido": True, "errores": []}
    ]
    ruta = next(r for r in falso.docs if r.endswith("/harry-potter.xml"))
    falso.docs[ruta] = falso.docs[ruta].replace("<control", "<resena></resena><control")
    fila = q(servicio, "Q5", slug="harry-potter").filas[0]
    assert fila["valido"] is False and fila["errores"]


def test_q6_borra_relee_y_recalcula_vivo(servicio: ServicioXml) -> None:
    proyeccion = ProyeccionFalsa()
    assert q(servicio, "Q6", proyeccion, slug="albus-dumbledore").filas == [
        {"slug": "albus-dumbledore", "borrados": 1, "quedan": 0}
    ]
    assert proyeccion.llamadas == [("albus-dumbledore", None)]
    q(servicio, "Q6", proyeccion, slug="harry-potter")
    assert proyeccion.llamadas == [
        ("albus-dumbledore", None),
        ("harry-potter", None),
    ]
    with pytest.raises(CharacterNotFoundError):
        q(servicio, "Q6", slug="harry-potter")


# --- QUERY_NOT_ALLOWED (T-19) --------------------------------------------------------------


@pytest.mark.parametrize(
    ("query", "variables"),
    [
        ("Q7", {}),
        ("for $p in collection('anuario') return $p", {}),
        ("Q1", {}),
        ("Q1", {"casa": "  "}),
        ("Q2", {"texto": "harry", "xquery": "1"}),
        ("Q3", {"casa": "gryffindor"}),
        ("Q4", {"slug": "harry-potter", "campo": "resena"}),
        ("Q6", {}),
    ],
)
def test_fuera_del_catalogo_o_sin_parametros(
    servicio: ServicioXml, falso: BaseXFalso, query: str, variables: dict[str, str]
) -> None:
    consultas = len(falso.consultas)
    with pytest.raises(QueryNotAllowedError):
        servicio.consultar(ConsultaXml(query=query, variables=variables))
    assert len(falso.consultas) == consultas  # no llega nada a BaseX


def test_slug_no_valido(servicio: ServicioXml) -> None:
    with pytest.raises(ValidationFailedError):
        q(servicio, "Q5", slug="../gryffindor")


# --- PUT, POST y DELETE de /sources/xml ----------------------------------------------------


def personaje(**cambios: Any) -> Personaje:
    datos: dict[str, Any] = {
        "id": 7,
        "slug": "neville-longbottom",
        "potterdb_id": "pdb-neville",
        "nombre": " Neville  Longbottom ",
        "nombre_original": None,
        "especie": None,
        "genero": None,
        "patronus": None,
        "varita": None,
        "ubicacion": None,
        "retrato_ref": None,
        "video_ref": None,
        "video_duracion_s": None,
        "casa": "Gryffindor",
        "rol": None,
        "descripcion": None,
        "vivo": None,
        "alias": ["Nev", "Nev"],
        "import_id": None,
        "actualizado_en": AHORA,
        "row_hash": "b" * 64,
        "borrado_en": None,
        "campos_editados": [],
    }
    datos.update(cambios)
    return Personaje(**datos)


def test_editar_escribe_campos_y_marca_solo_los_de_fuente(
    servicio: ServicioXml, falso: BaseXFalso
) -> None:
    proyeccion = ProyeccionFalsa()
    edicion = EdicionDocumental.model_validate(
        {"resena": "  Elegido  ", "familia": ["James", "", "James"], "muerte": None}
    )
    vista = servicio.editar("harry-potter", edicion, proyeccion, AHORA)
    assert vista.coleccion == "gryffindor" and vista.vivo is None
    assert vista.documento.resena == "Elegido"
    assert vista.documento.familia == ["James"]
    assert vista.documento.editados() == {"familia", "muerte"}
    assert proyeccion.llamadas == [("harry-potter", None)]
    # Nombre, alias y potterdb-id siguen siendo los de la fuente.
    assert doc(falso, "harry-potter").nombre == "Harry James Potter"


def test_editar_sin_muerte_no_toca_vivo(servicio: ServicioXml) -> None:
    proyeccion = ProyeccionFalsa()
    servicio.editar("harry-potter", EdicionDocumental(resena="x"), proyeccion, AHORA)
    assert proyeccion.llamadas == []


@pytest.mark.parametrize("clave", ["nombre", "alias", "casa", "potterdb_id", "control"])
def test_editar_claves_copiadas_es_read_only(servicio: ServicioXml, clave: str) -> None:
    with pytest.raises(XmlFieldReadOnlyError):
        servicio.editar("harry-potter", EdicionDocumental.model_validate({clave: "x"}))


def test_editar_rechaza_vacio_desconocido_y_no_encontrado(servicio: ServicioXml) -> None:
    with pytest.raises(ValidationFailedError):
        servicio.editar("harry-potter", EdicionDocumental())
    with pytest.raises(ValidationFailedError):
        servicio.editar("harry-potter", EdicionDocumental.model_validate({"patronus": "x"}))
    with pytest.raises(CharacterNotFoundError):
        servicio.editar("nadie", EdicionDocumental(resena="x"))


def test_editar_invalido_no_guarda_ni_confirma(servicio: ServicioXml, falso: BaseXFalso) -> None:
    antes = dict(falso.docs)
    with pytest.raises(XmlValidationFailedError):
        servicio.editar("harry-potter", EdicionDocumental(familia=["x" * 501]))
    assert falso.docs == antes


def test_crear_copia_identidad_y_marca_lo_enviado(servicio: ServicioXml, falso: BaseXFalso) -> None:
    proyeccion = ProyeccionFalsa()
    alta = AltaDocumental(slug="neville-longbottom", muerte="?", resena="Herbología", familia=[])
    vista = servicio.crear(alta, personaje(), proyeccion, AHORA)
    assert vista.ruta == "gryffindor/neville-longbottom.xml" and vista.vivo is False
    assert vista.documento.nombre == "Neville Longbottom"
    assert vista.documento.alias == ["Nev"]
    assert vista.documento.potterdb_id == "pdb-neville"
    assert vista.documento.editados() == {"muerte"}
    assert proyeccion.llamadas == [("neville-longbottom", False)]
    with pytest.raises(SlugAlreadyExistsError):
        servicio.crear(alta, personaje(), proyeccion, AHORA)


def test_crear_sin_casa_y_sin_campos(servicio: ServicioXml) -> None:
    proyeccion = ProyeccionFalsa()
    vista = servicio.crear(
        AltaDocumental(slug="neville-longbottom"), personaje(casa=None), proyeccion
    )
    assert vista.coleccion == "sin-casa" and vista.documento.control == []
    assert proyeccion.llamadas == [("neville-longbottom", None)]


def test_crear_rechaza_claves_copiadas(servicio: ServicioXml) -> None:
    alta = AltaDocumental.model_validate({"slug": "neville-longbottom", "casa": "Hufflepuff"})
    with pytest.raises(XmlFieldReadOnlyError):
        servicio.crear(alta, personaje())


def test_claves_y_crudo(servicio: ServicioXml) -> None:
    assert [c.slug for c in servicio.claves()][:1] == ["albus-dumbledore"]
    ruta, xml = servicio.crudo("luna-lovegood")
    assert ruta == "ravenclaw/luna-lovegood.xml" and xml.startswith("<personaje")


def test_vivo_de() -> None:
    assert vivo_de("1998") is False and vivo_de(None) is None and vivo_de("") is None
    assert vivo_de("null") is None
