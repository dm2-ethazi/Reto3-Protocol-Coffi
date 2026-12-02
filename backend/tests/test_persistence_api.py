"""POST /persistence/run y GET /persistence/run/{run_id} (contrato §3 y §4.6, #15)."""

from datetime import UTC, datetime
from typing import Any

from fastapi import FastAPI
from fastapi.testclient import TestClient

from app.core.errors import PersistenceIncompleteError, PersistenceRunNotFoundError
from app.models.persistencia import EstadoRun, InformePersistencia, ModoPersistencia

URL = "/api/v1/persistence/run"


class ServicioFalso:
    def __init__(self, configurado: bool = True) -> None:
        self.configurado = configurado
        self.estados: dict[str, EstadoRun] = {}
        self.lanzados: list[str] = []

    def comprobar(self, modo: ModoPersistencia) -> None:
        if not self.configurado:
            raise PersistenceIncompleteError(f"{modo} necesita PostgreSQL")

    def guardar_estado(self, estado: EstadoRun) -> None:
        self.estados[estado.run_id] = estado

    def lanzar(self, estado: EstadoRun) -> EstadoRun:
        self.lanzados.append(estado.modo)
        final = estado.model_copy(
            update={
                "estado": "ok",
                "informe": InformePersistencia(modo=estado.modo),
                "terminado_en": datetime.now(UTC),
            }
        )
        self.guardar_estado(final)
        return final

    def estado(self, run_id: str) -> EstadoRun:
        if run_id not in self.estados:
            raise PersistenceRunNotFoundError()
        return self.estados[run_id]


def test_run_202_y_consulta(app: FastAPI, client: TestClient, auth_headers: dict[str, str]) -> None:
    servicio = ServicioFalso()
    app.state.persistence_service = servicio
    r = client.post(URL, json={"modo": "verify"}, headers=auth_headers)
    assert r.status_code == 202
    cuerpo: dict[str, Any] = r.json()
    assert cuerpo["modo"] == "verify" and servicio.lanzados == ["verify"]
    estado = client.get(f"{URL}/{cuerpo['run_id']}", headers=auth_headers).json()
    assert estado["estado"] == "ok" and estado["cliente"] == "desktop"
    assert estado["informe"]["por_tipo"] == {}


def test_run_errores(app: FastAPI, client: TestClient, auth_headers: dict[str, str]) -> None:
    app.state.persistence_service = ServicioFalso(configurado=False)
    r = client.post(URL, json={"modo": "rebuild"}, headers=auth_headers)
    assert r.status_code == 409 and r.json()["code"] == "PERSISTENCE_INCOMPLETE"
    assert client.post(URL, json={"modo": "borrar"}, headers=auth_headers).status_code == 400
    r = client.get(f"{URL}/20261202T080000Z-abcdef", headers=auth_headers)
    assert r.status_code == 404 and r.json()["code"] == "NOT_FOUND"
    assert client.post(URL, json={"modo": "verify"}).status_code == 401


def test_sin_configuracion_real_responde_409(
    client: TestClient, auth_headers: dict[str, str]
) -> None:
    r = client.post(URL, json={"modo": "verify"}, headers=auth_headers)
    assert r.status_code == 409 and r.json()["code"] == "PERSISTENCE_INCOMPLETE"
    r = client.get(f"{URL}/no-valido", headers=auth_headers)
    assert r.status_code == 404
