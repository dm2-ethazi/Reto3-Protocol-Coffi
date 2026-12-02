"""Rutas de /sources/xml y POST /sources/xml/query (contrato §3, §4.4 y §4.6, #13)."""

import json
from collections.abc import Iterator
from typing import Any

import pytest
from fastapi import FastAPI
from fastapi.testclient import TestClient

from app.api.deps import get_conexion_opcional
from app.api.v1.routes import sources_xml
from app.core.errors import CharacterNotFoundError
from app.services.xml import ServicioXml, ficha_desde_potterdb
from tests.basex_falso import FIXTURE, BaseXFalso, repo_con
from tests.test_xml_consultas import personaje

URL = "/api/v1/sources/xml"


class ConexionFalsa:
    def __init__(self) -> None:
        self.commits = 0
        self.rollbacks = 0

    def commit(self) -> None:
        self.commits += 1

    def rollback(self) -> None:
        self.rollbacks += 1


class PostgresFalso:
    """Sustituye a RepositorioPostgres en la ruta: identidad y proyección vivo."""

    vivos: list[tuple[str, bool | None]] = []

    def __init__(self, conexion: Any) -> None:
        self.conexion = conexion

    def detalle(self, slug: str) -> Any:
        if slug != "neville-longbottom":
            raise CharacterNotFoundError()
        return personaje()

    def actualizar_vivo(self, slug: str, vivo: bool | None) -> bool:
        PostgresFalso.vivos.append((slug, vivo))
        return True


@pytest.fixture
def falso() -> BaseXFalso:
    return BaseXFalso()


@pytest.fixture
def conexion(
    app: FastAPI, falso: BaseXFalso, monkeypatch: pytest.MonkeyPatch
) -> Iterator[ConexionFalsa]:
    servicio = ServicioXml(repo_con(falso))
    for recurso in json.loads(FIXTURE.read_text(encoding="utf-8"))["data"]:
        ficha = ficha_desde_potterdb(recurso)
        if ficha is not None:
            servicio.cargar_narrativa(ficha)
    app.state.xml_service = servicio
    conexion = ConexionFalsa()

    def dependencia() -> Iterator[ConexionFalsa]:
        yield conexion

    app.dependency_overrides[get_conexion_opcional] = dependencia
    monkeypatch.setattr(sources_xml, "RepositorioPostgres", PostgresFalso)
    PostgresFalso.vivos = []
    yield conexion
    app.dependency_overrides.clear()


def test_sin_basex_responde_503(client: TestClient, auth_headers: dict[str, str]) -> None:
    r = client.get(f"{URL}/characters", headers=auth_headers)
    assert r.status_code == 503 and r.json()["code"] == "BASEX_UNAVAILABLE"


def test_sin_token(client: TestClient) -> None:
    assert client.post(f"{URL}/query", json={"query": "Q3"}).status_code == 401


def test_listar_y_ver_documento(
    client: TestClient, auth_headers: dict[str, str], conexion: ConexionFalsa
) -> None:
    claves = client.get(f"{URL}/characters", headers=auth_headers).json()
    assert {c["slug"] for c in claves} >= {"harry-potter", "garrick-ollivander"}
    r = client.get(f"{URL}/characters/harry-potter", headers=auth_headers)
    assert r.status_code == 200 and r.headers["content-type"].startswith("application/xml")
    assert r.headers["x-ruta"] == "gryffindor/harry-potter.xml"
    assert client.get(f"{URL}/characters/nadie", headers=auth_headers).status_code == 404


def test_put_resena_como_la_envia_el_escritorio(
    client: TestClient, auth_headers: dict[str, str], conexion: ConexionFalsa
) -> None:
    r = client.put(
        f"{URL}/characters/harry-potter", json={"resena": "El niño que vivió"}, headers=auth_headers
    )
    assert r.status_code == 200
    assert r.json()["documento"]["resena"] == "El niño que vivió"
    assert r.json()["documento"]["control"] == []
    assert conexion.commits == 1 and PostgresFalso.vivos == []
    # El escritorio manda "" para vaciarla.
    r = client.put(f"{URL}/characters/harry-potter", json={"resena": ""}, headers=auth_headers)
    assert r.json()["documento"]["resena"] is None


def test_put_muerte_recalcula_vivo_en_la_misma_peticion(
    client: TestClient, auth_headers: dict[str, str], conexion: ConexionFalsa
) -> None:
    r = client.put(
        f"{URL}/characters/harry-potter", json={"muerte": "2 May 1998"}, headers=auth_headers
    )
    assert r.json()["vivo"] is False
    assert PostgresFalso.vivos == [("harry-potter", False)] and conexion.commits == 1


def test_put_campo_de_solo_lectura(
    client: TestClient, auth_headers: dict[str, str], conexion: ConexionFalsa
) -> None:
    r = client.put(
        f"{URL}/characters/harry-potter",
        json={"nombre": "Harry J. Potter", "resena": "x"},
        headers=auth_headers,
    )
    assert r.status_code == 409 and r.json()["code"] == "XML_FIELD_READ_ONLY"
    assert conexion.rollbacks == 1 and conexion.commits == 0


def test_put_xml_invalido_revierte_postgresql(
    client: TestClient, auth_headers: dict[str, str], conexion: ConexionFalsa
) -> None:
    r = client.put(
        f"{URL}/characters/harry-potter",
        json={"muerte": "ok", "familia": ["x" * 501]},
        headers=auth_headers,
    )
    assert r.status_code == 422 and r.json()["code"] == "XML_VALIDATION_FAILED"
    assert conexion.rollbacks == 1 and conexion.commits == 0


def test_post_crea_ficha_con_identidad_de_postgresql(
    client: TestClient, auth_headers: dict[str, str], conexion: ConexionFalsa
) -> None:
    cuerpo = {"slug": "neville-longbottom", "puestos": ["Profesor de Herbología"]}
    r = client.post(f"{URL}/characters", json=cuerpo, headers=auth_headers)
    assert r.status_code == 201
    assert r.headers["location"] == f"/api/v1{URL[7:]}/characters/neville-longbottom"
    assert r.json()["ruta"] == "gryffindor/neville-longbottom.xml"
    assert (
        client.post(f"{URL}/characters", json=cuerpo, headers=auth_headers).json()["code"]
        == "SLUG_ALREADY_EXISTS"
    )
    r = client.post(f"{URL}/characters", json={"slug": "nadie"}, headers=auth_headers)
    assert r.status_code == 404


def test_post_sin_postgresql(
    app: FastAPI, client: TestClient, auth_headers: dict[str, str], conexion: ConexionFalsa
) -> None:
    def sin_conexion() -> Iterator[None]:
        yield None

    app.dependency_overrides[get_conexion_opcional] = sin_conexion
    r = client.post(f"{URL}/characters", json={"slug": "x"}, headers=auth_headers)
    assert r.status_code == 409 and r.json()["code"] == "PERSISTENCE_INCOMPLETE"
    # Sin PostgreSQL, PUT sigue escribiendo el XML.
    r = client.put(f"{URL}/characters/harry-potter", json={"muerte": "x"}, headers=auth_headers)
    assert r.status_code == 200


def test_delete_es_q6(
    client: TestClient, auth_headers: dict[str, str], conexion: ConexionFalsa
) -> None:
    r = client.delete(f"{URL}/characters/albus-dumbledore", headers=auth_headers)
    assert r.status_code == 204
    assert PostgresFalso.vivos == [("albus-dumbledore", None)]
    assert (
        client.delete(f"{URL}/characters/albus-dumbledore", headers=auth_headers).json()["code"]
        == "CHARACTER_NOT_FOUND"
    )


def test_query_como_la_lanza_capas(
    client: TestClient, auth_headers: dict[str, str], conexion: ConexionFalsa
) -> None:
    r = client.post(
        f"{URL}/query",
        json={"query": "Q1", "variables": {"casa": "Gryffindor"}},
        headers=auth_headers,
    )
    assert r.status_code == 200
    assert r.json()["total"] == 2 and r.json()["descripcion"] == "Personajes de una casa"
    r = client.post(
        f"{URL}/query",
        json={
            "query": "Q4",
            "variables": {"slug": "harry-potter", "campo": "muerte", "valor": "1998"},
        },
        headers=auth_headers,
    )
    assert r.json()["filas"][0]["marcado"] is True
    assert PostgresFalso.vivos == [("harry-potter", False)] and conexion.commits == 2


@pytest.mark.parametrize(
    "cuerpo",
    [
        {"query": "declare variable $x external; db:drop('anuario')"},
        {"query": "Q2"},
        {"query": "Q3", "variables": {"casa": "x"}},
    ],
)
def test_query_no_permitida(
    client: TestClient, auth_headers: dict[str, str], conexion: ConexionFalsa, cuerpo: Any
) -> None:
    r = client.post(f"{URL}/query", json=cuerpo, headers=auth_headers)
    assert r.status_code == 400 and r.json()["code"] == "QUERY_NOT_ALLOWED"
