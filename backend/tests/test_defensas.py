"""Pruebas de los límites de peticiones y de cuerpo (§6.1)."""

from pathlib import Path

import pytest
from fastapi import FastAPI, Request
from fastapi.testclient import TestClient
from pydantic import ValidationError

from app.core.config import Settings
from app.core.defensas import BodyLimitMiddleware, RateLimitMiddleware
from app.main import create_app
from app.models.personaje import PersonajeNuevo, PersonajePatch


def _app_defensas(
    *, limite: int = 2, limite_anonimo: int | None = None, limite_auth: int = 1
) -> FastAPI:
    app = FastAPI()

    @app.get("/health")
    def salud() -> dict[str, bool]:
        return {"ok": True}

    @app.get("/ok")
    def ok() -> dict[str, bool]:
        return {"ok": True}

    @app.get("/auth/token")
    def canje() -> dict[str, bool]:
        return {"ok": True}

    @app.post("/eco")
    async def eco(request: Request) -> dict[str, int]:
        return {"bytes": len(await request.body())}

    app.add_middleware(
        RateLimitMiddleware,
        limite=limite,
        limite_anonimo=limite_anonimo,
        limite_auth=limite_auth,
        ventana_s=60,
    )
    app.add_middleware(BodyLimitMiddleware, limite=16, limite_media=64)
    return app


def test_limite_por_cliente_devuelve_429() -> None:
    with TestClient(_app_defensas()) as cliente:
        assert cliente.get("/ok").status_code == 200
        assert cliente.get("/ok").status_code == 200
        respuesta = cliente.get("/ok")
        assert respuesta.status_code == 429
        assert respuesta.json()["code"] == "RATE_LIMITED"
        assert int(respuesta.headers["Retry-After"]) >= 1


def test_el_token_tiene_mas_cuota_que_la_ip() -> None:
    with TestClient(_app_defensas(limite=3, limite_anonimo=1)) as cliente:
        assert cliente.get("/ok").status_code == 200
        assert cliente.get("/ok").status_code == 429
        cabeceras = {"Authorization": "Bearer token-de-prueba"}
        for _ in range(3):
            assert cliente.get("/ok", headers=cabeceras).status_code == 200
        assert cliente.get("/ok", headers=cabeceras).status_code == 429


def test_health_no_gasta_cuota() -> None:
    with TestClient(_app_defensas()) as cliente:
        for _ in range(5):
            assert cliente.get("/health").status_code == 200


def test_auth_tiene_su_propia_cuota() -> None:
    with TestClient(_app_defensas(limite=10)) as cliente:
        assert cliente.get("/auth/token").status_code == 200
        assert cliente.get("/auth/token").status_code == 429


def test_cuerpo_demasiado_grande_devuelve_413() -> None:
    with TestClient(_app_defensas(limite=100)) as cliente:
        assert cliente.post("/eco", content=b"x" * 10).status_code == 200
        respuesta = cliente.post("/eco", content=b"x" * 40)
        assert respuesta.status_code == 413
        assert respuesta.json()["code"] == "PAYLOAD_TOO_LARGE"


def test_limite_de_media_es_mas_amplio() -> None:
    app = FastAPI()

    @app.post("/media/trozo")
    async def trozo(request: Request) -> dict[str, int]:
        return {"bytes": len(await request.body())}

    app.add_middleware(BodyLimitMiddleware, limite=16, limite_media=64)
    with TestClient(app) as cliente:
        assert cliente.post("/media/trozo", content=b"x" * 50).status_code == 200


def test_la_api_real_limita_y_respeta_health(tmp_path: Path) -> None:
    settings = Settings(
        api_tokens={"desktop": "token-de-prueba"},
        api_rate_limit_requests=2,
        api_rate_limit_auth_requests=1,
        database_url=None,
        basex_password=None,
        log_dir=tmp_path / "logs",
        data_dir=tmp_path / "data",
        environment="test",
    )
    cabeceras = {"Authorization": "Bearer token-de-prueba"}
    with TestClient(create_app(settings)) as cliente:
        for _ in range(3):
            assert cliente.get("/health").status_code == 200
        # Sin base de datos la ruta responde 409, pero cada intento gasta cuota.
        assert cliente.get("/api/v1/characters", headers=cabeceras).status_code == 409
        assert cliente.get("/api/v1/characters", headers=cabeceras).status_code == 409
        limite = cliente.get("/api/v1/characters", headers=cabeceras)
        assert limite.status_code == 429
        assert limite.json()["code"] == "RATE_LIMITED"


def test_alta_rechaza_nombre_vacio() -> None:
    with pytest.raises(ValidationError):
        PersonajeNuevo(slug="sin-nombre", nombre="   ")


def test_patch_vacio_no_es_valido() -> None:
    with pytest.raises(ValidationError):
        PersonajePatch()


def _peticion(ip_relevo: bytes | None) -> dict[str, object]:
    """Petición que llega siempre desde el agente local del relevo."""

    cabeceras = [] if ip_relevo is None else [(b"x-coffi-ip", ip_relevo)]
    return {"type": "http", "client": ("127.0.0.1", 5000), "headers": cabeceras}


def test_la_ip_del_relevo_solo_vale_si_se_confia_en_el() -> None:
    """Sin activarlo, la cabecera no permite fingir otra IP."""

    async def vacia(*_: object) -> None:
        return None

    cerrado = RateLimitMiddleware(vacia)
    abierto = RateLimitMiddleware(vacia, confiar_relevo=True)
    assert cerrado._ip(_peticion(b"203.0.113.7")) == "127.0.0.1"
    assert abierto._ip(_peticion(b"203.0.113.7")) == "203.0.113.7"
    assert abierto._ip(_peticion(b"no-es-una-ip")) == "127.0.0.1"
    assert abierto._ip(_peticion(b"\xff")) == "127.0.0.1"
    assert abierto._ip(_peticion(None)) == "127.0.0.1"
