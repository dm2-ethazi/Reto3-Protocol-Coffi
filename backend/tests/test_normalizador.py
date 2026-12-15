"""Normalización de la fuente PotterDB (contrato §4.2, issue #8)."""

import json
from pathlib import Path
from typing import Any

from app.core.limpieza import clasificar_rol
from app.models.personaje import FichaFuente, Varita
from app.services.normalizador import Normalizador

FIXTURE = Path(__file__).parent / "fixtures" / "potterdb_pagina.json"


def recursos() -> list[dict[str, Any]]:
    datos: dict[str, Any] = json.loads(FIXTURE.read_text(encoding="utf-8"))
    return list(datos["data"])


def ficha(indice: int) -> FichaFuente | None:
    return Normalizador().ficha(recursos()[indice])


def _recurso(**attributes: Any) -> dict[str, Any]:
    """Recurso mínimo de alumnado (casa Gryffindor) con los atributos pedidos."""

    base: dict[str, Any] = {"name": "X", "house": "Gryffindor"}
    base.update(attributes)
    return {"id": "abc", "attributes": base}


def test_normaliza_el_personaje_completo() -> None:
    harry = ficha(0)

    assert harry is not None
    assert harry.potterdb_id == "9e3f7ce4-b9a7-4244-b709-dae5c1f1d4a8"
    assert harry.slug == "harry-potter"
    assert harry.nombre == "Harry James Potter"
    assert harry.nombre_original == "Harry James Potter"
    assert harry.casa == "Gryffindor"
    assert harry.rol == "alumnado"
    assert harry.vivo is None
    assert harry.alias == ["The Boy Who Lived", "The Chosen One"]
    assert harry.varita == Varita(
        madera="Holly", nucleo="phoenix feather", longitud_cm=27.9
    )
    assert harry.varitas == "Acebo, pluma de fénix, 27,9 cm"
    assert len(harry.row_hash) == 64
    assert set(harry.row_hash) <= set("0123456789abcdef")


def test_vivo_se_deriva_de_died_y_vacio_es_desconocido() -> None:
    dumbledore = ficha(1)
    luna = ficha(2)

    assert dumbledore is not None and dumbledore.vivo is False
    assert luna is not None and luna.vivo is None


def test_profesorado_por_sus_puestos_aunque_tenga_casa() -> None:
    recurso = _recurso(jobs=["Headmaster of Hogwarts"], titles=["Professor"])

    ficha_normalizada = Normalizador().ficha(recurso)

    assert ficha_normalizada is not None
    assert ficha_normalizada.rol == "profesorado"


def test_personaje_sin_casa_ni_plantilla_se_descarta() -> None:
    assert ficha(3) is None
    assert Normalizador().ficha({"id": "abc", "attributes": {"name": "Ollivander"}}) is None


def test_personaje_sin_nombre_se_descarta() -> None:
    assert ficha(4) is None


def test_recurso_sin_id_o_sin_attributes_se_descarta() -> None:
    normalizador = Normalizador()

    assert normalizador.ficha({}) is None
    assert normalizador.ficha({"attributes": {"name": "Sin id"}}) is None
    assert normalizador.ficha({"id": "sin-attributes"}) is None
    assert normalizador.ficha({"id": "x", "attributes": ["no", "es", "objeto"]}) is None


def test_casa_desconocida_se_descarta() -> None:
    recurso = {"id": "abc", "attributes": {"name": "X", "house": "Mordor"}}

    assert Normalizador().ficha(recurso) is None


def test_casa_se_acepta_sin_importar_las_mayusculas() -> None:
    recurso = {"id": "abc", "attributes": {"name": "X", "house": "ravenclaw"}}
    esfinge = Normalizador().ficha(recurso)

    assert esfinge is not None and esfinge.casa == "Ravenclaw"


def test_aplana_la_lista_de_wands() -> None:
    recurso = _recurso(wands=["10¾', Vine, dragon heartstring"])
    normalizada = Normalizador().ficha(recurso)

    assert normalizada is not None
    assert normalizada.varita == Varita(
        madera="Vine", nucleo="dragon heartstring", longitud_cm=27.3
    )
    assert normalizada.varitas == "Vid, cuerda de corazón de dragón, 27,3 cm"


def test_aplana_la_varita_anidada_antigua() -> None:
    recurso = _recurso(
        wand={"wood": "Holly", "core": "Phoenix feather", "length": "27,9"}
    )
    normalizada = Normalizador().ficha(recurso)

    assert normalizada is not None
    assert normalizada.varita == Varita(
        madera="Holly", nucleo="Phoenix feather", longitud_cm=27.9
    )


def test_elige_la_varita_con_mas_datos_y_no_la_temporal() -> None:
    recurso = _recurso(
        wands=[
            "Unknown length, wood and core",
            "11', Holly, phoenix feather",
            "10', Vine, dragon heartstring (temporarily)",
        ]
    )
    normalizada = Normalizador().ficha(recurso)

    assert normalizada is not None
    assert normalizada.varita == Varita(
        madera="Holly", nucleo="phoenix feather", longitud_cm=27.9
    )
    assert normalizada.varitas == (
        "Acebo, pluma de fénix, 27,9 cm; Vid, cuerda de corazón de dragón, 25,4 cm"
    )


def test_varitas_devuelve_todas_con_texto_unico() -> None:
    recurso = _recurso(
        wands=[
            "15', Elder, Thestral tail hair core",
            "Unknown wand",
            "10¾', Vine, dragon heartstring",
            "11', Holly, phoenix feather",
            "12', Oak, unicorn hair",
            "9', Ash, dragon heartstring",
            "13', Willow, unicorn hair",
            "14', Yew, phoenix feather",
            "15', Elder, Thestral tail hair core",
        ]
    )
    normalizada = Normalizador().ficha(recurso)

    assert normalizada is not None
    assert normalizada.varitas is not None
    assert normalizada.varitas.count(";") == 6
    assert "Sauce, pelo de unicornio, 33 cm" in normalizada.varitas
    assert "Saúco, pelo de cola de testral, 38,1 cm" in normalizada.varitas


def test_varita_vacia_o_inesperada_es_null() -> None:
    normalizador = Normalizador()

    vacia = normalizador.ficha(_recurso(wands=[]))
    rara = normalizador.ficha(_recurso(wands=["Unknown length, wood and core"]))
    anidada = normalizador.ficha(_recurso(wand="Holly"))

    assert vacia is not None and vacia.varita is None and vacia.varitas is None
    assert rara is not None and rara.varita is None and rara.varitas is None
    assert anidada is not None and anidada.varita is None


def test_acentos_en_nfc_y_trim_sin_perder_el_original() -> None:
    recurso = _recurso(name="  Jose\u0301  ")
    normalizada = Normalizador().ficha(recurso)

    assert normalizada is not None
    assert normalizada.nombre == "José"
    assert normalizada.nombre_original == "  Jose\u0301  "
    assert normalizada.slug == "jose"


def test_nombres_con_signos_raros_y_citas_se_limpian() -> None:
    assert Normalizador().ficha(_recurso(name="Greywing[1]")).nombre == "Greywing"
    assert (
        Normalizador().ficha(_recurso(name="Andromeda Tonks (n\ufffde Black)")).nombre
        == "Andromeda Tonks (née Black)"
    )
    assert (
        Normalizador().ficha(_recurso(name="Unidentified 1992\ufffd1993 Music professor")).nombre
        == "Unidentified 1992-1993 Music professor"
    )


def test_nombre_solo_de_numeros_o_signos_se_descarta() -> None:
    assert Normalizador().ficha(_recurso(name="1234 ---")) is None
    assert Normalizador().ficha(_recurso(name="  [1]  ")) is None


def test_alias_limpia_vacios_duplicados_y_espacios() -> None:
    recurso = _recurso(alias_names=[" The Boy ", "the boy", "", None])
    normalizada = Normalizador().ficha(recurso)

    assert normalizada is not None
    assert normalizada.alias == ["The Boy"]


def test_alias_como_mucho_tres() -> None:
    recurso = _recurso(alias_names=["Uno", "Dos", "Tres", "Cuatro", "Cinco"])
    normalizada = Normalizador().ficha(recurso)

    assert normalizada is not None
    assert normalizada.alias == ["Uno", "Dos", "Tres"]


def test_rol_sale_de_la_clasificacion_y_no_de_un_campo_de_la_fuente() -> None:
    recurso = _recurso(role="algo", description="texto de la fuente")
    normalizada = Normalizador().ficha(recurso)

    assert normalizada is not None
    assert normalizada.rol == "alumnado"
    assert not hasattr(normalizada, "descripcion")


def test_clasificar_rol_acepta_maestro_y_descarta_lo_demas() -> None:
    assert clasificar_rol({"jobs": ["Maestro de Pociones"]}) == "profesorado"
    assert clasificar_rol({"house": "Hufflepuff"}) == "alumnado"
    assert clasificar_rol({"house": None, "jobs": ["Author"]}) is None


def test_huella_estable_y_sensible_a_los_campos_de_fuente() -> None:
    normalizador = Normalizador()

    una = normalizador.ficha(_recurso(house="Gryffindor"))
    dos = normalizador.ficha(_recurso(house="Gryffindor"))
    otra = normalizador.ficha(_recurso(house="Slytherin"))

    assert una is not None and dos is not None and otra is not None
    assert una.row_hash == dos.row_hash
    assert otra.row_hash != una.row_hash
