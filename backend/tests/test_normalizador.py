"""Normalización de la fuente PotterDB (contrato §4.2, issue #8)."""

import json
from pathlib import Path
from typing import Any

from app.models.personaje import FichaFuente, Varita
from app.services.normalizador import Normalizador

FIXTURE = Path(__file__).parent / "fixtures" / "potterdb_pagina.json"


def recursos() -> list[dict[str, Any]]:
    datos: dict[str, Any] = json.loads(FIXTURE.read_text(encoding="utf-8"))
    return list(datos["data"])


def ficha(indice: int) -> FichaFuente | None:
    return Normalizador().ficha(recursos()[indice])


def test_normaliza_el_personaje_completo() -> None:
    harry = ficha(0)

    assert harry is not None
    assert harry.potterdb_id == "9e3f7ce4-b9a7-4244-b709-dae5c1f1d4a8"
    assert harry.slug == "harry-potter"
    assert harry.nombre == "Harry James Potter"
    assert harry.nombre_original == "Harry James Potter"
    assert harry.casa == "Gryffindor"
    assert harry.vivo is None
    assert harry.alias == ["The Boy Who Lived", "The Chosen One"]
    assert harry.varita == Varita(
        madera="Holly", nucleo="phoenix feather", longitud_cm=27.9
    )
    assert len(harry.row_hash) == 64
    assert set(harry.row_hash) <= set("0123456789abcdef")


def test_vivo_se_deriva_de_died_y_vacio_es_desconocido() -> None:
    dumbledore = ficha(1)
    luna = ficha(2)

    assert dumbledore is not None and dumbledore.vivo is False
    assert luna is not None and luna.vivo is None


def test_sin_casa_es_null_y_alias_nulos_son_lista_vacia() -> None:
    ollivander = ficha(3)

    assert ollivander is not None
    assert ollivander.casa is None
    assert ollivander.alias == []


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
    recurso = {
        "id": "abc",
        "attributes": {
            "name": "X",
            "wands": ["10¾', Vine, dragon heartstring"],
        },
    }
    normalizada = Normalizador().ficha(recurso)

    assert normalizada is not None
    assert normalizada.varita == Varita(
        madera="Vine", nucleo="dragon heartstring", longitud_cm=27.3
    )


def test_aplana_la_varita_anidada_antigua() -> None:
    recurso = {
        "id": "abc",
        "attributes": {
            "name": "X",
            "wand": {"wood": "Holly", "core": "Phoenix feather", "length": "27,9"},
        },
    }
    normalizada = Normalizador().ficha(recurso)

    assert normalizada is not None
    assert normalizada.varita == Varita(
        madera="Holly", nucleo="Phoenix feather", longitud_cm=27.9
    )


def test_elige_la_varita_con_mas_datos_y_no_la_temporal() -> None:
    recurso = {
        "id": "abc",
        "attributes": {
            "name": "X",
            "wands": [
                "Unknown length, wood and core",
                "11', Holly, phoenix feather",
                "10', Vine, dragon heartstring (temporarily)",
            ],
        },
    }
    normalizada = Normalizador().ficha(recurso)

    assert normalizada is not None
    assert normalizada.varita == Varita(
        madera="Holly", nucleo="phoenix feather", longitud_cm=27.9
    )


def test_varita_vacia_o_inesperada_es_null() -> None:
    normalizador = Normalizador()

    vacia = normalizador.ficha({"id": "abc", "attributes": {"name": "X", "wands": []}})
    rara = normalizador.ficha(
        {
            "id": "abc",
            "attributes": {"name": "X", "wands": ["Unknown length, wood and core"]},
        }
    )
    anidada = normalizador.ficha(
        {"id": "abc", "attributes": {"name": "X", "wand": "Holly"}}
    )

    assert vacia is not None and vacia.varita is None
    assert rara is not None and rara.varita is None
    assert anidada is not None and anidada.varita is None


def test_acentos_en_nfc_y_trim_sin_perder_el_original() -> None:
    recurso = {"id": "abc", "attributes": {"name": "  Jose\u0301  "}}
    normalizada = Normalizador().ficha(recurso)

    assert normalizada is not None
    assert normalizada.nombre == "José"
    assert normalizada.nombre_original == "  Jose\u0301  "
    assert normalizada.slug == "jose"


def test_alias_limpia_vacios_duplicados_y_espacios() -> None:
    recurso = {
        "id": "abc",
        "attributes": {"name": "X", "alias_names": [" The Boy ", "the boy", "", None]},
    }
    normalizada = Normalizador().ficha(recurso)

    assert normalizada is not None
    assert normalizada.alias == ["The Boy"]


def test_alias_como_mucho_tres() -> None:
    recurso = {
        "id": "abc",
        "attributes": {"name": "X", "alias_names": ["Uno", "Dos", "Tres", "Cuatro", "Cinco"]},
    }
    normalizada = Normalizador().ficha(recurso)

    assert normalizada is not None
    assert normalizada.alias == ["Uno", "Dos", "Tres"]


def test_rol_y_descripcion_nunca_vienen_de_la_fuente() -> None:
    recurso = {
        "id": "abc",
        "attributes": {"name": "X", "role": "algo", "description": "texto de la fuente"},
    }
    normalizada = Normalizador().ficha(recurso)

    assert normalizada is not None
    assert normalizada.rol is None
    assert not hasattr(normalizada, "descripcion")


def test_huella_estable_y_sensible_a_los_campos_de_fuente() -> None:
    normalizador = Normalizador()

    una = normalizador.ficha({"id": "abc", "attributes": {"name": "X", "house": "Gryffindor"}})
    dos = normalizador.ficha({"id": "abc", "attributes": {"name": "X", "house": "Gryffindor"}})
    otra = normalizador.ficha({"id": "abc", "attributes": {"name": "X", "house": "Slytherin"}})

    assert una is not None and dos is not None and otra is not None
    assert una.row_hash == dos.row_hash
    assert otra.row_hash != una.row_hash
