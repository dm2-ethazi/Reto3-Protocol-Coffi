"""Descarga de PotterDB y evidencia cruda (contrato §4.2 paso 1, issue #8)."""

import hashlib
import json
from collections.abc import Callable
from pathlib import Path
from typing import Any
from uuid import UUID

import httpx
import pytest

from app.core.errors import PotterDbUnavailableError
from app.services.potterdb import EvidenciaCruda, ImportadorPotterDb

IMPORT_ID = UUID("00000000-0000-4000-8000-0000000000aa")
OTRA = UUID("00000000-0000-4000-8000-0000000000bb")

Manejador = Callable[[httpx.Request], httpx.Response]


def cuerpo(recursos: list[dict[str, Any]], *, siguiente: bool) -> bytes:
    datos: dict[str, Any] = {
        "data": recursos,
        "links": {
            "next": "https://api.potterdb.com/v1/characters?page[number]=2" if siguiente else None
        },
    }
    return json.dumps(datos).encode("utf-8")


def paginado(*paginas: bytes) -> Manejador:
    pendientes = list(paginas)

    def manejador(_: httpx.Request) -> httpx.Response:
        return httpx.Response(200, content=pendientes.pop(0))

    return manejador


def importador(tmp_path: Path, manejador: Manejador) -> ImportadorPotterDb:
    cliente = httpx.Client(
        base_url="https://api.potterdb.com/v1",
        transport=httpx.MockTransport(manejador),
    )
    return ImportadorPotterDb(
        cliente,
        EvidenciaCruda(tmp_path / "raw"),
        reintentos=3,
        espera_s=0,
    )


def test_recorre_las_paginas_y_guarda_la_evidencia(tmp_path: Path) -> None:
    primera = cuerpo([{"id": "a", "attributes": {"name": "A"}}], siguiente=True)
    segunda = cuerpo([{"id": "b", "attributes": {"name": "B"}}], siguiente=False)
    servicio = importador(tmp_path, paginado(primera, segunda))

    paginas = list(servicio.paginas(IMPORT_ID))
    servicio.confirmar()

    assert [pagina.numero for pagina in paginas] == [1, 2]
    assert [len(pagina.recursos) for pagina in paginas] == [1, 1]
    assert all(not pagina.sin_cambios for pagina in paginas)
    assert paginas[0].sha256 == hashlib.sha256(primera).hexdigest()

    evidencia = tmp_path / "raw"
    assert (evidencia / str(IMPORT_ID) / "pagina-0001.json").read_bytes() == primera
    indice = json.loads((evidencia / "indice.json").read_text(encoding="utf-8"))
    assert indice["paginas"]["1"]["sha256"] == hashlib.sha256(primera).hexdigest()
    assert indice["paginas"]["1"]["fichero"] == f"{IMPORT_ID}/pagina-0001.json"
    assert indice["paginas"]["1"]["descargada_en"]
    assert indice["paginas"]["2"]["sha256"] == hashlib.sha256(segunda).hexdigest()
    servicio.cerrar()


def test_la_pagina_sin_cambios_no_se_vuelve_a_guardar(tmp_path: Path) -> None:
    contenido = cuerpo([{"id": "a", "attributes": {"name": "A"}}], siguiente=False)
    servicio = importador(tmp_path, paginado(contenido, contenido))

    list(servicio.paginas(IMPORT_ID))
    servicio.confirmar()
    repetidas = list(servicio.paginas(OTRA))

    assert [pagina.sin_cambios for pagina in repetidas] == [True]
    assert not (tmp_path / "raw" / str(OTRA)).exists()


def test_la_pagina_cambiada_se_guarda_sin_pisar_la_anterior(tmp_path: Path) -> None:
    original = cuerpo([{"id": "a", "attributes": {"name": "A"}}], siguiente=False)
    cambiada = cuerpo(
        [{"id": "a", "attributes": {"name": "A", "house": "Gryffindor"}}], siguiente=False
    )
    servicio = importador(tmp_path, paginado(original, cambiada))

    list(servicio.paginas(IMPORT_ID))
    servicio.confirmar()
    nuevas = list(servicio.paginas(OTRA))
    servicio.confirmar()

    assert [pagina.sin_cambios for pagina in nuevas] == [False]
    assert (tmp_path / "raw" / str(IMPORT_ID) / "pagina-0001.json").read_bytes() == original
    assert (tmp_path / "raw" / str(OTRA) / "pagina-0001.json").read_bytes() == cambiada
    indice = json.loads((tmp_path / "raw" / "indice.json").read_text(encoding="utf-8"))
    assert indice["paginas"]["1"]["sha256"] == hashlib.sha256(cambiada).hexdigest()


def test_sin_confirmar_la_pagina_se_vuelve_a_procesar(tmp_path: Path) -> None:
    contenido = cuerpo([{"id": "a", "attributes": {"name": "A"}}], siguiente=False)
    servicio = importador(tmp_path, paginado(contenido, contenido))

    list(servicio.paginas(IMPORT_ID))
    # La transacción no llegó a confirmarse: el índice no marca la página como leída.
    repetidas = list(servicio.paginas(OTRA))

    assert [pagina.sin_cambios for pagina in repetidas] == [False]
    assert not (tmp_path / "raw" / "indice.json").exists()


def test_meta_pagination_last_detiene_el_recorrido(tmp_path: Path) -> None:
    datos: dict[str, Any] = {
        "data": [{"id": "a", "attributes": {"name": "A"}}],
        "meta": {"pagination": {"last": 1}},
        "links": {"next": "sigue anunciando otra página"},
    }
    servicio = importador(tmp_path, paginado(json.dumps(datos).encode("utf-8")))

    assert len(list(servicio.paginas(IMPORT_ID))) == 1


def test_sin_paginacion_se_queda_con_la_primera_pagina(tmp_path: Path) -> None:
    datos: dict[str, Any] = {"data": [{"id": "a", "attributes": {"name": "A"}}]}
    servicio = importador(tmp_path, paginado(json.dumps(datos).encode("utf-8")))

    assert len(list(servicio.paginas(IMPORT_ID))) == 1


def test_reintenta_tres_veces_y_devuelve_502(tmp_path: Path) -> None:
    intentos: list[httpx.Request] = []

    def manejador(peticion: httpx.Request) -> httpx.Response:
        intentos.append(peticion)
        return httpx.Response(503)

    with pytest.raises(PotterDbUnavailableError) as error:
        list(importador(tmp_path, manejador).paginas(IMPORT_ID))

    assert error.value.code.value == "POTTERDB_UNAVAILABLE"
    assert len(intentos) == 3
    assert intentos[0].url.params["page[size]"] == "100"
    assert intentos[0].url.path == "/v1/characters"


def test_json_inesperado_es_502(tmp_path: Path) -> None:
    def manejador(_: httpx.Request) -> httpx.Response:
        return httpx.Response(200, content=b'{"data": {"no": "es una lista"}}')

    with pytest.raises(PotterDbUnavailableError):
        list(importador(tmp_path, manejador).paginas(IMPORT_ID))


def test_cuerpo_que_no_es_json_es_502(tmp_path: Path) -> None:
    def manejador(_: httpx.Request) -> httpx.Response:
        return httpx.Response(200, content=b"<html>sin json</html>")

    with pytest.raises(PotterDbUnavailableError):
        list(importador(tmp_path, manejador).paginas(IMPORT_ID))


def test_error_de_red_es_502(tmp_path: Path) -> None:
    def manejador(peticion: httpx.Request) -> httpx.Response:
        raise httpx.ConnectError("sin red", request=peticion)

    with pytest.raises(PotterDbUnavailableError):
        list(importador(tmp_path, manejador).paginas(IMPORT_ID))


def test_imagen_pide_con_el_referer_de_potterdb(tmp_path: Path) -> None:
    vistos: list[httpx.Request] = []

    def manejador(peticion: httpx.Request) -> httpx.Response:
        vistos.append(peticion)
        return httpx.Response(200, headers={"content-type": "image/webp"}, content=b"RIFF")

    datos = importador(tmp_path, manejador).imagen(
        "https://static.wikia.nocookie.net/harrypotter/images/3/34/Hermione_Granger.jpg"
    )

    assert datos == b"RIFF"
    assert vistos[0].headers["referer"] == "https://potterdb.com/"


def test_indice_ilegible_se_ignora(tmp_path: Path) -> None:
    evidencia = EvidenciaCruda(tmp_path / "raw")
    evidencia.directorio.mkdir(parents=True)
    (evidencia.directorio / "indice.json").write_text("{no es json", encoding="utf-8")

    _, hay_que_procesarla = evidencia.guardar(IMPORT_ID, 1, b"{}")

    assert hay_que_procesarla is True
