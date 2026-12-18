"""POST /snapshots y traza ANR1 por HTTP."""

from collections.abc import Iterator
from pathlib import Path

from fastapi import FastAPI
from fastapi.testclient import TestClient

from app.core.config import Settings
from app.core.errors import BinaryCorruptedError
from app.services.snapshots import EntradaFuente, ServicioAnr1


def _medios(settings: Settings) -> None:
    carpeta = settings.media_dir / "harry-potter"
    carpeta.mkdir(parents=True)
    (carpeta / "retrato.jpg").write_bytes(b"\xff\xd8JPEG")


def test_export_202_y_estado_ok(
    client: TestClient, auth_headers: dict[str, str], settings: Settings
) -> None:
    _medios(settings)
    respuesta = client.post("/api/v1/snapshots", json={"modo": "export"}, headers=auth_headers)

    assert respuesta.status_code == 202
    cuerpo = respuesta.json()
    assert cuerpo["modo"] == "export"
    sid = cuerpo["snapshot_id"]
    estado = (settings.anr1_dir / f"{sid}.export.json").read_text(encoding="utf-8")
    assert '"estado": "ok"' in estado
    assert '"cliente": "desktop"' in estado
    assert (settings.anr1_dir / f"{sid}.anr").is_file()

    traza = client.get("/api/v1/characters/harry-potter/trace", headers=auth_headers)
    assert traza.status_code == 200
    capas = {c["capa"]: c for c in traza.json()["capas"]}
    assert capas["anr1"]["presente"] is True

    restaurar = client.post(
        "/api/v1/snapshots", json={"modo": "restore", "snapshot_id": sid}, headers=auth_headers
    )
    assert restaurar.status_code == 202
    assert (settings.restored_dir / sid / "media" / "harry-potter" / "retrato.jpg").is_file()


def test_requiere_token(client: TestClient) -> None:
    assert client.post("/api/v1/snapshots", json={"modo": "export"}).status_code == 401


def test_restore_sin_id_o_inexistente(client: TestClient, auth_headers: dict[str, str]) -> None:
    sin_id = client.post("/api/v1/snapshots", json={"modo": "restore"}, headers=auth_headers)
    assert sin_id.status_code == 400
    assert sin_id.json()["code"] == "VALIDATION_ERROR"

    falta = client.post(
        "/api/v1/snapshots",
        json={"modo": "restore", "snapshot_id": "20261127T080000Z-abcdef"},
        headers=auth_headers,
    )
    assert falta.status_code == 404
    assert falta.json()["code"] == "SNAPSHOT_NOT_FOUND"

    malo = client.post(
        "/api/v1/snapshots",
        json={"modo": "restore", "snapshot_id": "../../etc"},
        headers=auth_headers,
    )
    assert malo.status_code == 400


def test_ocupado_devuelve_409(
    app: FastAPI, client: TestClient, auth_headers: dict[str, str]
) -> None:
    servicio: ServicioAnr1 = app.state.snapshot_service
    with servicio._cerrojo.tomar():
        respuesta = client.post("/api/v1/snapshots", json={"modo": "export"}, headers=auth_headers)
    assert respuesta.status_code == 409
    assert respuesta.json()["code"] == "SNAPSHOT_IN_PROGRESS"


class FuenteRota:
    nombre = "rota"
    es_medio = False

    def __init__(self, error: Exception) -> None:
        self._error = error

    def entradas(self) -> Iterator[EntradaFuente]:
        raise self._error


def test_fallo_en_segundo_plano_queda_registrado(
    app: FastAPI, client: TestClient, auth_headers: dict[str, str], tmp_path: Path
) -> None:
    for error, codigo in (
        (BinaryCorruptedError("x"), "BINARY_CORRUPTED"),
        (RuntimeError("boom"), "INTERNAL_ERROR"),
    ):
        servicio = ServicioAnr1(tmp_path / "anr1", tmp_path / "rest", [FuenteRota(error)])
        app.state.snapshot_service = servicio
        respuesta = client.post("/api/v1/snapshots", json={"modo": "export"}, headers=auth_headers)
        assert respuesta.status_code == 202
        estado = servicio.estado(respuesta.json()["snapshot_id"])
        assert estado.estado == "error"
        assert estado.error == codigo
        assert estado.terminado_en is not None


def test_listado_estado_verify_y_descarga(
    client: TestClient, auth_headers: dict[str, str], settings: Settings
) -> None:
    """Consulta y descarga un fichero aunque se pierda su estado de exportación."""
    sid = client.post("/api/v1/snapshots", json={"modo": "export"}, headers=auth_headers).json()[
        "snapshot_id"
    ]
    estado = settings.anr1_dir / f"{sid}.export.json"
    assert client.get(f"/api/v1/snapshots/{sid}", headers=auth_headers).json()["estado"] == "ok"
    estado.write_text("{", encoding="utf-8")
    listado = client.get("/api/v1/snapshots", headers=auth_headers).json()
    assert listado["items"][0]["snapshot_id"] == sid
    assert listado["items"][0]["estado"] == "ok"
    estado.unlink()
    ruta = f"/api/v1/snapshots/{sid}"
    descargado = client.get(f"{ruta}/file", headers=auth_headers)
    assert descargado.headers["content-type"] == "application/octet-stream"
    assert descargado.headers["content-disposition"] == f'attachment; filename="{sid}.anr"'
    assert int(descargado.headers["content-length"]) == len(descargado.content)
    assert descargado.content == (settings.anr1_dir / f"{sid}.anr").read_bytes()
    verificado = client.post(
        "/api/v1/snapshots", json={"modo": "verify", "snapshot_id": sid}, headers=auth_headers
    )
    assert verificado.status_code == 202
    assert (
        client.get(ruta, params={"modo": "verify"}, headers=auth_headers).json()["estado"] == "ok"
    )
    assert client.get("/api/v1/snapshots/invalido/file", headers=auth_headers).status_code == 400
    assert client.get(f"{ruta}/file").status_code == 401


def test_listado_requiere_admin(client: TestClient, settings: Settings) -> None:
    """Un cliente con lectura no puede consultar ninguna ruta de copias."""
    settings.api_tokens["limitado"] = "limitado"
    settings.api_scopes["limitado"] = ["read"]
    headers = {"Authorization": "Bearer limitado"}
    for sufijo in ("", "/20261127T080000Z-abcdef", "/20261127T080000Z-abcdef/file"):
        assert client.get(f"/api/v1/snapshots{sufijo}", headers=headers).status_code == 403
