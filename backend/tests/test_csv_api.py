"""Pruebas HTTP de GET /exports/csv/characters y POST /imports/csv (#9)."""

import csv
import io
from datetime import UTC, datetime
from uuid import UUID

from fastapi.testclient import TestClient

from app.api.deps import get_conexion, get_csv_service
from app.models.csv import FichaCsv
from app.models.personaje import CampoEditado, Personaje, Ubicacion, Varita
from app.services.csv import ServicioCsv

IMPORT_ID = UUID("00000000-0000-4000-8000-000000000001")


def personaje() -> Personaje:
    return Personaje(
        id=1,
        slug="harry-potter",
        potterdb_id="3f1c0f9e-0000-4000-8000-000000000001",
        nombre="Harry Potter",
        nombre_original=None,
        especie="human",
        genero="male",
        casa="Gryffindor",
        rol="Estudiante",
        descripcion="El niño que vivió",
        patronus="ciervo",
        vivo=True,
        alias=["The Boy Who Lived"],
        varita=Varita(madera="Holly", nucleo="Phoenix feather", longitud_cm=27.9),
        ubicacion=Ubicacion(latitud=42.846718, longitud=-2.671635, nombre_lugar="Vitoria-Gasteiz"),
        retrato_ref=None,
        video_ref=None,
        video_duracion_s=None,
        import_id=IMPORT_ID,
        actualizado_en=datetime(2026, 11, 26, 9, 0, tzinfo=UTC),
        row_hash="a" * 64,
        borrado_en=None,
        campos_editados=[CampoEditado(campo="rol", autor="desktop")],
    )


class RepositorioFalso:
    def __init__(self, personas: list[Personaje] | None = None) -> None:
        self.personas = list(personas or [])
        self.escritas: list[FichaCsv] = []
        self.existentes: dict[str, Personaje] = {}

    def personajes(self) -> object:
        return iter(self.personas)

    def vaciar_personajes(self) -> None:
        self.personas = []

    def buscar_para_csv(self, slug: str, potterdb_id: str | None = None) -> Personaje | None:
        return self.existentes.get(slug)

    def guardar_csv(self, fila: FichaCsv, *, import_id: UUID) -> None:
        self.escritas.append(fila)

    def iniciar_importacion(self, import_id: UUID) -> None:
        return None

    def cerrar_importacion(self, import_id: UUID, **datos: object) -> None:
        return None


class ConexionFalsa:
    """Solo le importan los commits y los rollbacks que decide la ruta."""

    def __init__(self) -> None:
        self.commits = 0
        self.rollbacks = 0

    def cursor(self) -> object:
        raise AssertionError("El repositorio falso no usa cursores")

    def commit(self) -> None:
        self.commits += 1

    def rollback(self) -> None:
        self.rollbacks += 1


def preparar(client: TestClient, repo: RepositorioFalso) -> ConexionFalsa:
    """Sustituye el repositorio y la conexión de la API por dobles."""

    conexion = ConexionFalsa()
    client.app.dependency_overrides[get_csv_service] = lambda: ServicioCsv(repo)
    client.app.dependency_overrides[get_conexion] = lambda: conexion
    return conexion


def csv_valido() -> bytes:
    texto = "".join(ServicioCsv(RepositorioFalso([personaje()])).exportar())
    return texto.encode("utf-8")


def test_export_sin_token(client: TestClient) -> None:
    assert client.get("/api/v1/exports/csv/characters").status_code == 401


def test_export_sin_base_de_datos(client: TestClient, auth_headers: dict[str, str]) -> None:
    respuesta = client.get("/api/v1/exports/csv/characters", headers=auth_headers)

    assert respuesta.status_code == 409
    assert respuesta.json()["code"] == "PERSISTENCE_INCOMPLETE"


def test_export_descarga_el_csv_como_adjunto(
    client: TestClient, auth_headers: dict[str, str]
) -> None:
    preparar(client, RepositorioFalso([personaje()]))

    respuesta = client.get("/api/v1/exports/csv/characters", headers=auth_headers)

    fecha = datetime.now(UTC).date().isoformat()
    assert respuesta.status_code == 200
    assert respuesta.headers["content-type"].startswith("text/csv")
    assert respuesta.headers["content-disposition"] == (
        f'attachment; filename="anuario-{fecha}.csv"'
    )
    filas = list(csv.reader(io.StringIO(respuesta.text, newline="")))
    assert len(filas) == 2
    assert filas[0][:3] == ["id", "slug", "nombre"]
    assert filas[1][1] == "harry-potter"


def test_import_merge_confirma_la_transaccion(
    client: TestClient, auth_headers: dict[str, str]
) -> None:
    repo = RepositorioFalso()
    conexion = preparar(client, repo)

    respuesta = client.post(
        "/api/v1/imports/csv",
        content=csv_valido(),
        headers={**auth_headers, "Content-Type": "text/csv"},
    )

    assert respuesta.status_code == 202
    informe = respuesta.json()
    assert informe["modo"] == "merge"
    assert informe["altas"] == 1
    assert informe["filas"] == 1
    assert conexion.commits == 1
    assert conexion.rollbacks == 0
    assert len(repo.escritas) == 1


def test_import_dry_run_revierte(client: TestClient, auth_headers: dict[str, str]) -> None:
    repo = RepositorioFalso()
    conexion = preparar(client, repo)

    respuesta = client.post(
        "/api/v1/imports/csv?modo=dry-run",
        content=csv_valido(),
        headers={**auth_headers, "Content-Type": "text/csv"},
    )

    assert respuesta.status_code == 202
    assert respuesta.json()["modo"] == "dry-run"
    assert conexion.rollbacks == 1
    assert conexion.commits == 0


def test_import_con_csv_invalido_no_escribe(
    client: TestClient, auth_headers: dict[str, str]
) -> None:
    repo = RepositorioFalso()
    conexion = preparar(client, repo)

    respuesta = client.post(
        "/api/v1/imports/csv",
        content=b"id,slug\n1,harry-potter\n",
        headers={**auth_headers, "Content-Type": "text/csv"},
    )

    assert respuesta.status_code == 400
    assert respuesta.json()["code"] == "VALIDATION_ERROR"
    assert conexion.commits == 0
    assert repo.escritas == []
