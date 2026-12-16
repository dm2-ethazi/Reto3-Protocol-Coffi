"""Fixtures comunes. La suite no depende del .env ni de las variables de quien la ejecuta."""

import os
from collections.abc import Iterator
from pathlib import Path

import pytest
from fastapi import FastAPI
from fastapi.testclient import TestClient

from app.core.config import Settings, get_settings
from app.core.security import hash_password


def _variables_de_configuracion() -> list[str]:
    """Variables del entorno que `Settings` leería (no distingue mayúsculas)."""

    return [nombre for nombre in os.environ if nombre.lower() in Settings.model_fields]


# Antes de importar app.main, que crea la aplicación al importarse: sin .env ni variables
# heredadas, DATABASE_URL, BASEX_PASSWORD y el resto valen lo que diga cada prueba.
Settings.model_config["env_file"] = None
for _nombre in _variables_de_configuracion():
    del os.environ[_nombre]

from app.main import create_app  # noqa: E402


@pytest.fixture(autouse=True)
def configuracion_aislada(monkeypatch: pytest.MonkeyPatch) -> Iterator[None]:
    """Cada prueba empieza sin configuración heredada; la que la necesite usa `setenv`."""

    for nombre in _variables_de_configuracion():
        monkeypatch.delenv(nombre)
    get_settings.cache_clear()
    yield
    get_settings.cache_clear()


@pytest.fixture
def settings(tmp_path: Path) -> Settings:
    return Settings(
        api_tokens={"desktop": "test-token", "unity": "test-unity"},
        api_scopes={"unity": ["read"]},
        api_users={
            "jairo": {
                "password_hash": hash_password("secreto", iterations=1000),
                "token": "test-jairo",
                "scopes": ["read"],
            }
        },
        # Aísla del .env local (en CI no existe): ni PostgreSQL ni BaseX reales.
        database_url=None,
        basex_password=None,
        log_dir=tmp_path / "logs",
        data_dir=tmp_path / "data",
        app_version="test",
        environment="test",
    )


@pytest.fixture
def app(settings: Settings) -> FastAPI:
    return create_app(settings)


@pytest.fixture
def client(app: FastAPI) -> Iterator[TestClient]:
    with TestClient(app) as test_client:
        yield test_client


@pytest.fixture
def auth_headers() -> dict[str, str]:
    return {"Authorization": "Bearer test-token"}
