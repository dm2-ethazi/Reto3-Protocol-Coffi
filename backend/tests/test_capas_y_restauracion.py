"""Capas de solo lectura, listado de importaciones y restauración por almacén (T-18, T-36)."""

import csv
import io
import json
from datetime import UTC, datetime
from pathlib import Path
from typing import Any
from uuid import UUID

import httpx
import pytest
from fastapi.testclient import TestClient

from app.api.deps import (
    get_conexion,
    get_conexion_opcional,
    get_csv_service,
    get_repositorio,
    get_xml_service,
)
from app.core.config import Settings
from app.core.errors import CharacterNotFoundError
from app.core.limpieza import vivo_de
from app.models.importacion import ConservadosPorAlmacen, InformeImportacion
from app.models.personaje import CampoEditado, Personaje
from app.repositories.postgres import RepositorioPostgres
from app.services.csv import ServicioCsv
from app.services.importacion import ServicioImportacion, ejecutar_importacion
from app.services.normalizador import Normalizador
from app.services.xml import ServicioXml, ficha_desde_potterdb
from tests.basex_falso import FIXTURE, BaseXFalso, repo_con
from tests.test_characters_api import personaje
from tests.test_importacion_servicio import ImportadorFalso, pagina
from tests.test_repositorio_postgres import ConexionFalsa, fila

IMPORT_ID = UUID("00000000-0000-4000-8000-0000000000ee")


def recursos() -> list[dict[str, Any]]:
    return list(json.loads(FIXTURE.read_text(encoding="utf-8"))["data"])


def harry() -> dict[str, Any]:
    return next(r for r in recursos() if r["attributes"].get("slug") == "harry-potter")


def fuente_nombre() -> str:
    return str(harry()["attributes"]["name"])


def guardar_evidencia(settings: Settings, datos: list[dict[str, Any]]) -> None:
    carpeta = settings.potterdb_dir / str(IMPORT_ID)
    carpeta.mkdir(parents=True)
    (carpeta / "pagina-0001.json").write_text(json.dumps({"data": datos}), encoding="utf-8")
    meta = {
        "sha256": "a" * 64,
        "fichero": f"{IMPORT_ID}/pagina-0001.json",
        "descargada_en": "2026-12-01T09:00:00+00:00",
    }
    (settings.potterdb_dir / "indice.json").write_text(
        json.dumps({"paginas": {"1": meta}}), encoding="utf-8"
    )


class Repo:
    """Doble del repositorio para las rutas nuevas."""

    def __init__(self, *filas: Personaje) -> None:
        self.filas = {f.slug: f for f in filas}
        self.vivos: list[tuple[str, bool | None]] = []
        self.restaurados: list[list[str]] = []

    def detalle(self, slug: str) -> Personaje:
        if slug not in self.filas:
            raise CharacterNotFoundError()
        return self.filas[slug]

    def fila_personaje(self, slug: str) -> Personaje | None:
        return self.filas.get(slug)

    def pagina_filas(self, *, limite: int, desde: int) -> list[Personaje]:
        return list(self.filas.values())[desde : desde + limite]

    def contar_filas(self) -> int:
        return len(self.filas)

    def personajes(self) -> list[Personaje]:
        return list(self.filas.values())

    def restaurar(self, slug: str, fuente: Any, campos: list[str]) -> Personaje:
        self.restaurados.append(campos)
        actual = self.filas[slug]
        nuevo = actual.model_copy(
            update={
                **{c: getattr(fuente, c) for c in campos},
                "campos_editados": [m for m in actual.campos_editados if m.campo not in campos],
            }
        )
        self.filas[slug] = nuevo
        return nuevo

    def actualizar_vivo(self, slug: str, vivo: bool | None) -> bool:
        self.vivos.append((slug, vivo))
        return True


class Conexion:
    def __init__(self) -> None:
        self.commits = 0
        self.rollbacks = 0

    def commit(self) -> None:
        self.commits += 1

    def rollback(self) -> None:
        self.rollbacks += 1


def preparar(client: TestClient, repo: Repo, xml: ServicioXml | None = None) -> Conexion:
    conexion = Conexion()
    client.app.dependency_overrides[get_repositorio] = lambda: repo
    client.app.dependency_overrides[get_conexion] = lambda: conexion
    client.app.dependency_overrides[get_conexion_opcional] = lambda: None
    client.app.dependency_overrides[get_xml_service] = lambda: xml
    return conexion


def documento_editado(basex: BaseXFalso, **cambios: str) -> ServicioXml:
    """Documento de Harry importado y con familia y muerte editadas a mano."""

    servicio = ServicioXml(repo_con(basex))
    narrativa = ficha_desde_potterdb(harry(), IMPORT_ID)
    assert narrativa is not None
    servicio.cargar_narrativa(narrativa.model_copy(update={"casa": "Slytherin"}))
    for campo, valor in cambios.items():
        servicio._q4("harry-potter", campo, valor, None, None)
    return servicio


# --- T-18: capas de solo lectura --------------------------------------------------------


@pytest.mark.parametrize("capa", ["json", "csv", "relational"])
@pytest.mark.parametrize("metodo", ["POST", "PUT", "PATCH", "DELETE"])
def test_t18_escribir_en_una_capa_de_solo_lectura(
    client: TestClient, auth_headers: dict[str, str], capa: str, metodo: str
) -> None:
    for ruta in (f"/{capa}/characters", f"/{capa}/characters/harry-potter"):
        respuesta = client.request(metodo, f"/api/v1/sources{ruta}", headers=auth_headers)

        assert respuesta.status_code == 409
        assert respuesta.json()["code"] == "LAYER_READ_ONLY"


def test_escritura_sin_token_es_401(client: TestClient) -> None:
    assert client.delete("/api/v1/sources/json/characters/harry-potter").status_code == 401


def test_capa_json(client: TestClient, auth_headers: dict[str, str], settings: Settings) -> None:
    preparar(client, Repo())
    sin_importar = client.get("/api/v1/sources/json/characters", headers=auth_headers)
    assert sin_importar.json()["code"] == "SOURCE_NOT_IMPORTED"

    guardar_evidencia(settings, recursos())
    pagina_2 = client.get(
        "/api/v1/sources/json/characters?page=2&size=2", headers=auth_headers
    ).json()
    assert pagina_2["total"] == len(recursos())
    assert [i["recurso"] for i in pagina_2["items"]] == recursos()[2:4]

    uno = client.get("/api/v1/sources/json/characters/harry-potter", headers=auth_headers).json()
    assert uno["recurso"] == harry()
    assert (uno["pagina"], uno["sha256"]) == (1, "a" * 64)

    nadie = client.get("/api/v1/sources/json/characters/nadie", headers=auth_headers)
    assert nadie.status_code == 404


def test_capa_csv(client: TestClient, auth_headers: dict[str, str]) -> None:
    repo = Repo(personaje(), personaje(slug="luna", nombre="Luna"))
    preparar(client, repo)
    client.app.dependency_overrides[get_csv_service] = lambda: ServicioCsv(repo)  # type: ignore[arg-type]

    todo = client.get("/api/v1/sources/csv/characters", headers=auth_headers)
    uno = client.get("/api/v1/sources/csv/characters/luna", headers=auth_headers)

    assert todo.headers["content-type"].startswith("text/csv")
    assert len(list(csv.reader(io.StringIO(todo.text)))) == 3
    filas = list(csv.reader(io.StringIO(uno.text)))
    assert len(filas) == 2
    assert len(filas[0]) == 23
    assert filas[1][1] == "luna"
    assert (
        client.get("/api/v1/sources/csv/characters/nadie", headers=auth_headers).status_code == 404
    )


def test_capa_relational(client: TestClient, auth_headers: dict[str, str]) -> None:
    preparar(client, Repo(personaje()))

    lista = client.get("/api/v1/sources/relational/characters", headers=auth_headers).json()
    uno = client.get(
        "/api/v1/sources/relational/characters/harry-potter", headers=auth_headers
    ).json()

    assert (lista["page"], lista["size"], lista["total"]) == (1, 25, 1)
    assert uno == lista["items"][0]
    assert uno["id"] == 1
    assert uno["varita"]["madera"] == "Holly"
    assert uno["ubicacion"]["nombre_lugar"] == "Vitoria-Gasteiz"
    assert (
        client.get("/api/v1/sources/relational/characters/nadie", headers=auth_headers).status_code
        == 404
    )


# --- marcas «editado» y restauración ----------------------------------------------------


def test_la_ficha_expone_las_marcas_de_los_dos_almacenes(
    client: TestClient, auth_headers: dict[str, str]
) -> None:
    xml = documento_editado(BaseXFalso(), familia="Padrino")
    preparar(client, Repo(personaje(campos_editados=[CampoEditado(campo="nombre")])), xml)

    ficha = client.get("/api/v1/characters/harry-potter", headers=auth_headers).json()

    assert [m["campo"] for m in ficha["campos_editados"]] == ["nombre"]
    assert [m["campo"] for m in ficha["campos_editados_xml"]] == ["familia"]


def test_la_ficha_sobrevive_sin_basex(client: TestClient, auth_headers: dict[str, str]) -> None:
    def caido(_peticion: httpx.Request) -> httpx.Response:
        raise httpx.ConnectError("sin BaseX")

    preparar(client, Repo(personaje()), ServicioXml(repo_con(caido)))

    respuesta = client.get("/api/v1/characters/harry-potter", headers=auth_headers)

    assert respuesta.status_code == 200
    assert respuesta.json()["campos_editados_xml"] is None


RESTORE = "/api/v1/characters/harry-potter/restore-source"


def editado() -> Personaje:
    marcas = [CampoEditado(campo="nombre"), CampoEditado(campo="casa")]
    return personaje(nombre="Harry J. Potter", casa="Slytherin", campos_editados=marcas)


def test_t36_restaura_en_los_dos_almacenes(
    client: TestClient, auth_headers: dict[str, str], settings: Settings
) -> None:
    guardar_evidencia(settings, recursos())
    basex = BaseXFalso()
    xml = documento_editado(basex, familia="Padrino", muerte="2 May 1998", resena="Mía")
    repo = Repo(editado())
    conexion = preparar(client, repo, xml)
    fuente = ficha_desde_potterdb(harry())
    assert fuente is not None

    respuesta = client.post(
        RESTORE,
        headers=auth_headers,
        json={"campos": ["nombre", "casa", "familia", "muerte", "genero", "puestos"]},
    )

    assert respuesta.status_code == 200, respuesta.text
    cuerpo = respuesta.json()
    assert cuerpo["restaurados"] == {"postgres": ["nombre", "casa"], "xml": ["familia", "muerte"]}
    assert cuerpo["omitidos"] == ["genero", "puestos"]
    assert cuerpo["personaje"]["nombre"] == fuente_nombre()
    assert cuerpo["personaje"]["campos_editados"] == []
    assert cuerpo["personaje"]["campos_editados_xml"] == []
    assert list(basex.docs) == ["gryffindor/harry-potter.xml"]
    documento = xml.abrir("harry-potter")
    assert documento is not None
    assert documento[1].familia == fuente.familia[:5]
    assert documento[1].muerte == fuente.muerte
    assert documento[1].resena == "Mía"
    assert repo.vivos == [("harry-potter", vivo_de(fuente.muerte))]
    assert conexion.commits == 1


def test_restaurar_con_basex_caido_no_deja_nada_a_medias(
    client: TestClient, auth_headers: dict[str, str], settings: Settings
) -> None:
    guardar_evidencia(settings, recursos())
    basex = BaseXFalso()
    documento_editado(basex, familia="Padrino")

    def falla_al_escribir(peticion: httpx.Request) -> httpx.Response:
        if b"db:put" in peticion.content:
            raise httpx.ConnectError("sin BaseX")
        return basex(peticion)

    def caido(_peticion: httpx.Request) -> httpx.Response:
        raise httpx.ConnectError("sin BaseX")

    for manejador in (falla_al_escribir, caido):
        antes = dict(basex.docs)
        conexion = preparar(client, Repo(editado()), ServicioXml(repo_con(manejador)))

        respuesta = client.post(
            RESTORE, headers=auth_headers, json={"campos": ["nombre", "familia"]}
        )

        assert respuesta.status_code == 503
        assert respuesta.json()["code"] == "BASEX_UNAVAILABLE"
        assert (conexion.commits, conexion.rollbacks) == (0, 1)
        assert basex.docs == antes


def test_restaurar_campos_documentales_sin_capa_xml_es_503(
    client: TestClient, auth_headers: dict[str, str]
) -> None:
    preparar(client, Repo(editado()))

    respuesta = client.post(RESTORE, headers=auth_headers, json={"campos": ["familia"]})

    assert respuesta.status_code == 503


@pytest.mark.parametrize("campo", ["resena", "rol", "ubicacion", "vivo", "inventado"])
def test_campo_no_restaurable(client: TestClient, auth_headers: dict[str, str], campo: str) -> None:
    preparar(client, Repo(editado()))

    respuesta = client.post(RESTORE, headers=auth_headers, json={"campos": [campo]})

    assert respuesta.status_code == 400
    assert respuesta.json()["code"] == "VALIDATION_ERROR"
    assert campo in respuesta.json()["message"]


def test_restaurar_algo_sin_marca_no_escribe(
    client: TestClient, auth_headers: dict[str, str]
) -> None:
    repo = Repo(personaje())
    preparar(client, repo)

    respuesta = client.post(RESTORE, headers=auth_headers, json={"campos": ["nombre"]})

    assert respuesta.json()["omitidos"] == ["nombre"]
    assert repo.restaurados == []


def test_restaurar_lo_que_no_esta_en_la_fuente(
    client: TestClient, auth_headers: dict[str, str], settings: Settings
) -> None:
    guardar_evidencia(settings, [])
    preparar(client, Repo(editado()))

    respuesta = client.post(RESTORE, headers=auth_headers, json={"campos": ["nombre"]})

    assert respuesta.status_code == 409
    assert respuesta.json()["code"] == "SOURCE_NOT_IMPORTED"


def test_repositorio_restaura_y_retira_solo_esas_marcas() -> None:
    marcas = [{"campo": "nombre"}, {"campo": "alias"}, {"campo": "varita"}]
    conexion = ConexionFalsa(([fila(campos_editados=marcas)], None), ([fila()], None))
    fuente = Normalizador().ficha(harry())
    assert fuente is not None

    RepositorioPostgres(conexion).restaurar("harry-potter", fuente, ["nombre", "varita"])

    consulta, parametros = conexion.cursores[1].consultas[0]
    assert "nombre = %(nombre)s" in consulta
    assert "::tipo_varita" in consulta
    assert "alias =" not in consulta
    assert json.loads(parametros["campos_editados"]) == [{"campo": "alias"}]


# --- informe de importación -------------------------------------------------------------


def informe(**cambios: Any) -> InformeImportacion:
    base: dict[str, Any] = {
        "import_id": IMPORT_ID,
        "estado": "ok",
        "iniciada_en": datetime(2026, 12, 1, 9, 0, tzinfo=UTC),
    }
    return InformeImportacion(**(base | cambios))


def test_listado_de_importaciones(client: TestClient, auth_headers: dict[str, str]) -> None:
    class Importaciones:
        def importaciones(self, *, limite: int, desde: int) -> list[InformeImportacion]:
            assert (limite, desde) == (10, 10)
            return [
                informe(
                    conservados_por_edicion=2,
                    conservados_por_almacen=ConservadosPorAlmacen(relational=1, xml=1),
                )
            ]

        def contar_importaciones(self) -> int:
            return 11

    preparar(client, Importaciones())  # type: ignore[arg-type]

    cuerpo = client.get("/api/v1/imports?page=2&size=10", headers=auth_headers).json()

    assert (cuerpo["page"], cuerpo["size"], cuerpo["total"]) == (2, 10, 11)
    assert cuerpo["items"][0]["conservados_por_almacen"] == {"relational": 1, "xml": 1}


def test_repositorio_lista_importaciones_y_filas() -> None:
    fila_importacion = {
        "id": IMPORT_ID,
        "iniciada_en": datetime(2026, 12, 1, 9, 0, tzinfo=UTC),
        "estado": "ok",
        "conservados_por_edicion": 3,
        "conservados_relational": 1,
        "conservados_xml": 2,
    }
    conexion = ConexionFalsa(
        ([fila_importacion], None),
        ([{"total": 1}], None),
        ([fila()], None),
        ([fila()], None),
        ([{"total": 7}], None),
    )
    repo = RepositorioPostgres(conexion)

    [uno] = repo.importaciones(limite=25, desde=0)

    assert uno.conservados_por_almacen == ConservadosPorAlmacen(relational=1, xml=2)
    assert repo.contar_importaciones() == 1
    assert repo.fila_personaje("harry-potter") is not None
    assert len(repo.pagina_filas(limite=25, desde=0)) == 1
    assert repo.contar_filas() == 7
    assert "ORDER BY iniciada_en DESC" in conexion.cursores[0].consultas[0][0]

    escritura = ConexionFalsa()
    RepositorioPostgres(escritura).finalizar_importacion(IMPORT_ID, conservados_xml=2)
    assert escritura.cursores[0].consultas[0][1] == {"id": IMPORT_ID, "xml": 2}


def test_la_importacion_termina_con_los_conservados_del_xml() -> None:
    basex = BaseXFalso()
    xml = documento_editado(basex, familia="Padrino")
    pasos: list[Any] = []

    class Repositorio(Repo):
        def completar_descripcion(self, slug: str, texto: str) -> bool:
            return False

        def upsert(self, ficha: Any, *, import_id: UUID) -> Any:
            from app.models.personaje import ResultadoUpsert

            return ResultadoUpsert(
                accion="actualizacion",
                id=1,
                slug=ficha.slug,
                potterdb_id=ficha.potterdb_id,
                slug_fuente=ficha.slug,
                slug_cambia=False,
                campos_conservados=["nombre"],
            )

        def cerrar_importacion(self, _id: UUID, **datos: Any) -> None:
            pasos.append((datos["estado"], datos["conservados_por_edicion"]))

        def finalizar_importacion(self, _id: UUID, *, conservados_xml: int) -> None:
            pasos.append(("ok", conservados_xml))

        def importacion(self, _id: UUID) -> None:
            return None

    servicio = ServicioImportacion(
        ImportadorFalso([pagina([harry()])]),  # type: ignore[arg-type]
        Normalizador(),
        xml,
    )

    ejecutar_importacion(
        servicio,
        Repositorio(personaje()),  # type: ignore[arg-type]
        Conexion(),  # type: ignore[arg-type]
        IMPORT_ID,
    )

    assert pasos == [("en_curso", 1), ("ok", 1)]


def test_openapi_publica_las_rutas_nuevas(client: TestClient) -> None:
    rutas = client.get("/openapi.json").json()["paths"]

    assert "get" in rutas["/api/v1/imports"]
    assert "post" in rutas["/api/v1/characters/{slug}/restore-source"]
    for capa in ("json", "csv", "relational"):
        assert "get" in rutas[f"/api/v1/sources/{capa}/characters"]
        assert "get" in rutas[f"/api/v1/sources/{capa}/characters/{{slug}}"]


def test_evidencia_fuera_de_la_carpeta_se_ignora(settings: Settings, tmp_path: Path) -> None:
    from app.services.evidencia import FuenteJson

    settings.potterdb_dir.mkdir(parents=True)
    (settings.potterdb_dir / "indice.json").write_text(
        json.dumps({"paginas": {"1": {"fichero": "../../../fuera.json"}}}), encoding="utf-8"
    )

    assert list(FuenteJson(settings.potterdb_dir).recursos()) == []
