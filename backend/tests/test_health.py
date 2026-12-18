"""GET /health: PostgreSQL se comprueba de verdad (issue #1)."""

from __future__ import annotations

import shutil
from typing import Any

import httpx
import psycopg
import pytest
from fastapi.testclient import TestClient

from app.core.config import Settings
from app.services.health import build_health
from app.services.xml import ServicioXml
from tests.basex_falso import BaseXFalso, repo_con

# La capa binaria depende de ffmpeg/ffprobe en el PATH: si no están, no se inventa `ok`.
BINARIA = "ok" if shutil.which("ffprobe") and shutil.which("ffmpeg") else "not_configured"


class _Cursor:
    def fetchone(self) -> tuple[int]:
        return (1,)


class _Conexion:
    def __enter__(self) -> _Conexion:
        return self

    def __exit__(self, *exc_info: object) -> None:
        return None

    def execute(self, consulta: str) -> _Cursor:
        return _Cursor()


def test_health_is_public(client: TestClient) -> None:
    response = client.get("/health")

    assert response.status_code == 200
    body = response.json()
    assert body["estado"] == "degraded"
    assert body == {"estado": "degraded", "version": ""}
    body = build_health(client.app.state.settings).model_dump()
    assert set(body["capas"]) == {"json", "csv", "xml", "binary", "relational"}
    assert body["capas"]["binary"]["estado"] == BINARIA
    assert all(
        capa["estado"] == "not_configured"
        for nombre, capa in body["capas"].items()
        if nombre != "binary"
    )


def test_health_comprueba_postgres(
    client: TestClient, settings: Settings, monkeypatch: pytest.MonkeyPatch
) -> None:
    settings.database_url = "postgresql://postgres:clave@db:5432/anuario"
    monkeypatch.setattr(psycopg, "connect", lambda *args, **kwargs: _Conexion())

    body = build_health(settings).model_dump()

    assert body["estado"] == "degraded"  # las capas XML/binaria aún no existen
    assert body["capas"]["relational"]["estado"] == "ok"
    assert body["capas"]["csv"]["estado"] == "ok"
    assert body["capas"]["xml"]["estado"] == "not_configured"
    assert body["capas"]["binary"]["estado"] == BINARIA


def test_health_detecta_postgres_caido(
    client: TestClient, settings: Settings, monkeypatch: pytest.MonkeyPatch
) -> None:
    settings.database_url = "postgresql://postgres:clave@db:5432/anuario"

    def caido(*args: object, **kwargs: object) -> _Conexion:
        raise psycopg.OperationalError("sin base")

    monkeypatch.setattr(psycopg, "connect", caido)

    body = build_health(settings).model_dump()

    assert body["estado"] == "degraded"
    assert body["capas"]["relational"] == {"estado": "down", "detalle": "PostgreSQL no responde"}
    assert body["capas"]["csv"]["estado"] == "down"


def test_health_comprueba_basex_de_verdad(client: TestClient, app: Any) -> None:
    app.state.xml_service = ServicioXml(repo_con(BaseXFalso()))
    assert build_health(app.state.settings, app.state.xml_service.disponible).model_dump()["capas"][
        "xml"
    ] == {"estado": "ok", "detalle": None}

    def caido(_peticion: Any) -> Any:
        raise httpx.ConnectError("sin BaseX")

    app.state.xml_service = ServicioXml(repo_con(caido))
    assert (
        build_health(app.state.settings, app.state.xml_service.disponible).model_dump()["capas"][
            "xml"
        ]["estado"]
        == "down"
    )
