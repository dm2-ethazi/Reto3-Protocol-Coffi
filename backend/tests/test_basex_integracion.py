"""Contra un BaseX 11 real: BASEX_TEST_URL=http://admin:clave@127.0.0.1:8984.

Usa una base propia (`anuario` se borra y se recrea), así que no apuntes a la de la demo.
Cubre T-05 (Q1–Q3 sobre una colección de prueba), T-06 en el servidor y T-24 (la
modificación sobrevive a reabrir la base).
"""

import json
import os
from collections.abc import Iterator
from pathlib import Path
from urllib.parse import urlsplit

import httpx
import pytest

from app.cli.narrativa import cargar
from app.core.errors import XmlValidationFailedError
from app.repositories.basex import XSD_POR_DEFECTO, RepositorioBaseX
from app.services.xml import ServicioXml, ficha_desde_potterdb

FIXTURE = Path(__file__).parent / "fixtures" / "potterdb_pagina.json"


@pytest.fixture
def repo() -> Iterator[RepositorioBaseX]:
    url = os.environ.get("BASEX_TEST_URL")
    if not url:
        pytest.skip("Define BASEX_TEST_URL=http://usuario:clave@host:8984 para probar BaseX")
    partes = urlsplit(url)
    cliente = httpx.Client(
        base_url=f"{partes.scheme}://{partes.hostname}:{partes.port or 8984}",
        auth=(partes.username or "admin", partes.password or ""),
        timeout=10,
    )
    repo = RepositorioBaseX(cliente, XSD_POR_DEFECTO.read_text(encoding="utf-8"))
    repo.consultar("if (db:exists('anuario')) then db:drop('anuario') else ()")
    yield repo
    cliente.close()


def test_carga_q1_q2_q3_y_persistencia(repo: RepositorioBaseX) -> None:
    servicio = ServicioXml(repo)
    informe = cargar(servicio, [FIXTURE])
    # Ollivander no es alumnado ni profesorado y la otra ficha no tiene nombre.
    assert informe["alta"] == 3 and informe["descartes"] == 2 and informe["errores"] == []
    assert cargar(servicio, [FIXTURE])["sin_cambios"] == 3

    q1 = repo.consultar(
        "for $p in collection('anuario/gryffindor')/personaje order by $p/nombre "
        "return string($p/@slug)"
    ).split()
    assert q1 == ["albus-dumbledore", "harry-potter"]

    q2 = repo.consultar(
        "declare variable $t external; "
        "for $p in collection('anuario')/personaje "
        "where contains(lower-case($p/nombre), $t) or (some $a in $p/alias satisfies "
        "contains(lower-case($a), $t)) return string($p/@slug)",
        {"t": "loony"},
    ).split()
    assert q2 == ["luna-lovegood"]

    q3 = json.loads(
        repo.consultar(
            "json:serialize(map:merge(for $c in ('gryffindor','ravenclaw','sin-casa') "
            "return map { $c: count(collection('anuario/' || $c)) }))"
        )
    )
    assert q3 == {"gryffindor": 2, "ravenclaw": 1, "sin-casa": 0}

    claves = {c.slug: c for c in repo.claves()}
    assert claves["luna-lovegood"].coleccion == "ravenclaw"
    assert "garrick-ollivander" not in claves


def test_validacion_en_el_servidor_y_movimiento(repo: RepositorioBaseX) -> None:
    servicio = ServicioXml(repo)
    datos = json.loads(FIXTURE.read_text(encoding="utf-8"))["data"][0]
    ficha = ficha_desde_potterdb(datos)
    assert ficha is not None
    servicio.cargar_narrativa(ficha)

    with pytest.raises(XmlValidationFailedError):
        servicio.cargar_narrativa(ficha.model_copy(update={"alias": ["A", "A"]}))

    movido = servicio.cargar_narrativa(ficha.model_copy(update={"casa": "Hufflepuff"}))
    assert movido.movido_desde == "gryffindor"
    assert [c.ruta for c in repo.claves()] == ["hufflepuff/harry-potter.xml"]
    assert repo.borrar("harry-potter") == 1


def test_catalogo_q1_q6_contra_basex_real(repo: RepositorioBaseX) -> None:
    """T-05, T-19 y T-24 con las consultas del catálogo de #13."""

    from app.core.errors import QueryNotAllowedError
    from app.models.documento import ConsultaXml

    servicio = ServicioXml(repo)
    cargar(servicio, [FIXTURE])

    def q(query: str, **variables: str) -> list[dict[str, object]]:
        return servicio.consultar(ConsultaXml(query=query, variables=variables)).filas

    assert [f["slug"] for f in q("Q1", casa="Gryffindor")] == [
        "albus-dumbledore",
        "harry-potter",
    ]
    assert [f["slug"] for f in q("Q2", texto="LOONY")] == ["luna-lovegood"]
    assert {f["casa"]: f["total"] for f in q("Q3")}["ravenclaw"] == 1

    fila = q("Q4", slug="harry-potter", campo="familia", valor='["James Potter", "Lily Potter"]')
    assert fila[0]["valor"] == ["James Potter", "Lily Potter"] and fila[0]["marcado"] is True
    q("Q4", slug="harry-potter", campo="resena", valor="El niño que vivió")
    q("Q4", slug="luna-lovegood", campo="titulos", valor="")
    with pytest.raises(XmlValidationFailedError):
        q("Q4", slug="harry-potter", campo="nacimiento", valor="x" * 501)

    # La modificación sigue ahí al releer y vuelve a validar con el XSD (Q5).
    _, xml = servicio.crudo("harry-potter")
    assert "<resena>El niño que vivió</resena>" in xml
    assert q("Q5", slug="harry-potter") == [{"slug": "harry-potter", "valido": True, "errores": []}]
    # Una recarga de PotterDB no pisa la familia marcada ni la reseña.
    cargar(servicio, [FIXTURE])
    _, xml = servicio.crudo("harry-potter")
    assert "<miembro>Lily Potter</miembro>" in xml and "El niño que vivió" in xml

    with pytest.raises(QueryNotAllowedError):
        q("for $p in collection('anuario') return $p")
    assert q("Q6", slug="luna-lovegood") == [{"slug": "luna-lovegood", "borrados": 1, "quedan": 0}]
