from __future__ import annotations

import psycopg
import pytest
from fastapi import FastAPI
from fastapi.testclient import TestClient

from app.core.errors import PersistenceIncompleteError
from app.models.trace import LayerTrace
from app.repositories.probes import PostgresProbe
from app.services.trace import TraceService, default_trace_service


class FakeProbe:
    def __init__(
        self,
        capa: str,
        presente: bool,
        checksum: str | None = None,
        tamano: int | None = None,
    ) -> None:
        self.capa = capa
        self.presente = presente
        self.checksum = checksum
        self.tamano = tamano

    def consultar(self, slug: str) -> LayerTrace:
        return LayerTrace(
            capa=self.capa,
            presente=self.presente,
            checksum=self.checksum if self.presente else None,
            tamano=self.tamano if self.presente else None,
        )


class _CursorTraza:
    def __init__(self, fila: dict[str, object] | None) -> None:
        self._fila = fila
        self.consultas: list[tuple[str, object]] = []

    def execute(self, consulta: str, parametros: object = None) -> None:
        self.consultas.append((consulta, parametros))

    def fetchone(self) -> dict[str, object] | None:
        return self._fila

    def close(self) -> None:
        return None


class _ConexionTraza:
    def __init__(self, fila: dict[str, object] | None) -> None:
        self.fila = fila
        self.cursor_traza = _CursorTraza(fila)

    def __enter__(self) -> _ConexionTraza:
        return self

    def __exit__(self, *exc_info: object) -> None:
        return None

    def cursor(self) -> _CursorTraza:
        return self.cursor_traza


def test_postgres_probe_devuelve_row_hash_y_tamano(monkeypatch: pytest.MonkeyPatch) -> None:
    conexion = _ConexionTraza({"row_hash": "a" * 64, "tamano": 321})
    monkeypatch.setattr(psycopg, "connect", lambda *args, **kwargs: conexion)

    traza = PostgresProbe("postgresql://x").consultar("harry-potter")

    assert traza == LayerTrace(
        capa="postgresql",
        presente=True,
        checksum=f"sha256:{'a' * 64}",
        tamano=321,
    )
    assert conexion.cursor_traza.consultas[0][1] == ["harry-potter"]


def test_postgres_probe_ausente_si_no_hay_fila(monkeypatch: pytest.MonkeyPatch) -> None:
    monkeypatch.setattr(psycopg, "connect", lambda *args, **kwargs: _ConexionTraza(None))

    traza = PostgresProbe("postgresql://x").consultar("nadie")

    assert traza == LayerTrace(capa="postgresql", presente=False)


def test_postgres_probe_sin_base_no_dice_que_no_existe(monkeypatch: pytest.MonkeyPatch) -> None:
    def caido(*args: object, **kwargs: object) -> _ConexionTraza:
        raise psycopg.OperationalError("sin base")

    monkeypatch.setattr(psycopg, "connect", caido)

    with pytest.raises(PersistenceIncompleteError):
        PostgresProbe("postgresql://x").consultar("harry-potter")


def test_default_trace_service_incluye_postgres_primero(monkeypatch: pytest.MonkeyPatch) -> None:
    conexion = _ConexionTraza({"row_hash": "b" * 64, "tamano": 10})
    monkeypatch.setattr(psycopg, "connect", lambda *args, **kwargs: conexion)

    capas = default_trace_service(postgres=PostgresProbe("postgresql://x")).trace("harry-potter")

    assert [capa.capa for capa in capas] == ["postgresql", "basex", "anr1"]
    assert capas[0].presente is True


def test_trace_returns_three_layers(
    app: FastAPI,
    client: TestClient,
    auth_headers: dict[str, str],
) -> None:
    app.state.trace_service = TraceService(
        [
            FakeProbe("postgresql", True, "sha256:pg", 120),
            FakeProbe("basex", True, "sha256:xml", 80),
            FakeProbe("anr1", False),
        ]
    )

    response = client.get("/api/v1/characters/harry-potter/trace", headers=auth_headers)

    assert response.status_code == 200
    body = response.json()
    assert body["slug"] == "harry-potter"
    assert [capa["capa"] for capa in body["capas"]] == ["postgresql", "basex", "anr1"]
    assert body["capas"][0] == {
        "capa": "postgresql",
        "presente": True,
        "checksum": "sha256:pg",
        "tamano": 120,
    }
    assert body["capas"][2]["presente"] is False
