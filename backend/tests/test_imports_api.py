"""Pruebas HTTP de POST /imports y GET /imports/{id} (#8)."""

from collections.abc import Iterator
from datetime import UTC, datetime
from typing import Any
from uuid import UUID

import pytest
from fastapi.testclient import TestClient

from app.api.deps import get_conexion, get_import_service, get_repositorio
from app.api.v1.routes import imports
from app.core.errors import DBIntegrityError, ImportInProgressError
from app.models.importacion import InformeImportacion
from app.services.importacion import ServicioImportacion
from app.services.normalizador import Normalizador

IMPORT_ID = UUID("00000000-0000-4000-8000-0000000000dd")


class ImportadorFalso:
    """No descarga nada: el trabajo de fondo se sustituye en estas pruebas."""

    def __init__(self) -> None:
        self.cerrado = False

    def paginas(self, _import_id: UUID) -> Iterator[Any]:
        return iter(())

    def confirmar(self) -> None:
        return None

    def cerrar(self) -> None:
        self.cerrado = True


class RepositorioFalso:
    """Registra el alta de la importación y devuelve el informe preparado."""

    def __init__(
        self,
        informe: InformeImportacion | None = None,
        *,
        en_curso: bool = False,
    ) -> None:
        self.informe = informe
        self.iniciada: UUID | None = None
        self.error: Exception | None = None
        self.en_curso = en_curso

    def iniciar_importacion(self, import_id: UUID) -> None:
        if self.error is not None:
            raise self.error
        if self.en_curso:
            raise ImportInProgressError()
        self.iniciada = import_id

    def importacion(self, _import_id: UUID) -> InformeImportacion | None:
        return self.informe


class ConexionFalsa:
    def __init__(self) -> None:
        self.commits = 0
        self.rollbacks = 0

    def cursor(self) -> Any:
        raise AssertionError("el repositorio falso no usa cursores")

    def commit(self) -> None:
        self.commits += 1

    def rollback(self) -> None:
        self.rollbacks += 1


def preparar(client: TestClient, repo: RepositorioFalso) -> ConexionFalsa:
    """Sustituye repositorio, conexión e importador por dobles."""

    conexion = ConexionFalsa()
    servicio = ServicioImportacion(ImportadorFalso(), Normalizador())  # type: ignore[arg-type]
    client.app.dependency_overrides[get_repositorio] = lambda: repo
    client.app.dependency_overrides[get_conexion] = lambda: conexion
    client.app.dependency_overrides[get_import_service] = lambda: servicio
    return conexion


def test_import_sin_token(client: TestClient) -> None:
    assert client.post("/api/v1/imports").status_code == 401


def test_import_sin_base_de_datos(client: TestClient, auth_headers: dict[str, str]) -> None:
    respuesta = client.post("/api/v1/imports", headers=auth_headers)

    assert respuesta.status_code == 409
    assert respuesta.json()["code"] == "PERSISTENCE_INCOMPLETE"


def test_import_registra_la_pasada_y_lanza_el_trabajo(
    client: TestClient,
    auth_headers: dict[str, str],
    monkeypatch: pytest.MonkeyPatch,
) -> None:
    repo = RepositorioFalso()
    conexion = preparar(client, repo)
    lanzado: list[tuple[str, UUID]] = []

    def en_segundo_plano(dsn: str, _servicio: ServicioImportacion, import_id: UUID) -> None:
        lanzado.append((dsn, import_id))

    monkeypatch.setattr(imports, "_en_segundo_plano", en_segundo_plano)

    respuesta = client.post("/api/v1/imports", headers=auth_headers)

    assert respuesta.status_code == 202
    import_id = UUID(respuesta.json()["import_id"])
    assert repo.iniciada == import_id
    assert lanzado == [("", import_id)]
    assert conexion.commits == 1


def test_import_en_curso_devuelve_409(client: TestClient, auth_headers: dict[str, str]) -> None:
    # El cerrojo lo impone el índice único de PostgreSQL, no un threading.Lock local.
    preparar(client, RepositorioFalso(en_curso=True))

    respuesta = client.post("/api/v1/imports", headers=auth_headers)

    assert respuesta.status_code == 409
    assert respuesta.json()["code"] == "IMPORT_IN_PROGRESS"


def test_import_que_no_se_registra_revierte_la_transaccion(
    client: TestClient, auth_headers: dict[str, str]
) -> None:
    repo = RepositorioFalso()
    repo.error = DBIntegrityError()
    conexion = preparar(client, repo)

    respuesta = client.post("/api/v1/imports", headers=auth_headers)

    assert respuesta.status_code == 409
    assert conexion.rollbacks == 1


def test_estado_de_la_importacion(client: TestClient, auth_headers: dict[str, str]) -> None:
    informe = InformeImportacion(
        import_id=IMPORT_ID,
        estado="ok",
        iniciada_en=datetime(2026, 12, 1, 9, 0, tzinfo=UTC),
        terminada_en=datetime(2026, 12, 1, 9, 0, 2, tzinfo=UTC),
        paginas=2,
        altas=3,
        actualizaciones=1,
        descartes=1,
    )
    preparar(client, RepositorioFalso(informe))

    respuesta = client.get(f"/api/v1/imports/{IMPORT_ID}", headers=auth_headers)

    assert respuesta.status_code == 200
    cuerpo = respuesta.json()
    assert cuerpo["import_id"] == str(IMPORT_ID)
    assert (cuerpo["paginas"], cuerpo["altas"], cuerpo["descartes"]) == (2, 3, 1)


def test_importacion_desconocida_es_404(client: TestClient, auth_headers: dict[str, str]) -> None:
    preparar(client, RepositorioFalso())

    respuesta = client.get(f"/api/v1/imports/{IMPORT_ID}", headers=auth_headers)

    assert respuesta.status_code == 404
    assert respuesta.json()["code"] == "NOT_FOUND"


def test_id_que_no_es_uuid_es_400(client: TestClient, auth_headers: dict[str, str]) -> None:
    preparar(client, RepositorioFalso())

    respuesta = client.get("/api/v1/imports/no-es-uuid", headers=auth_headers)

    assert respuesta.status_code == 400
    assert respuesta.json()["code"] == "VALIDATION_ERROR"


def test_importacion_fallida_expone_el_codigo_en_el_informe(
    client: TestClient, auth_headers: dict[str, str]
) -> None:
    informe = InformeImportacion(
        import_id=IMPORT_ID,
        estado="error",
        iniciada_en=datetime(2026, 12, 1, 9, 0, tzinfo=UTC),
        terminada_en=datetime(2026, 12, 1, 9, 0, 2, tzinfo=UTC),
        error="POTTERDB_UNAVAILABLE",
    )
    preparar(client, RepositorioFalso(informe))

    respuesta = client.get(f"/api/v1/imports/{IMPORT_ID}", headers=auth_headers)

    assert respuesta.status_code == 200
    assert respuesta.json()["estado"] == "error"
    assert respuesta.json()["error"] == "POTTERDB_UNAVAILABLE"
