from collections.abc import Iterator
from pathlib import Path

import pytest
from fastapi import FastAPI
from fastapi.testclient import TestClient

from app.core.config import Settings
from app.core.security import hash_password
from app.main import create_app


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
