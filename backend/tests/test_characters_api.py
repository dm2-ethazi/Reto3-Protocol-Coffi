"""Pruebas HTTP del CRUD de /characters y /houses (issue #7, contrato §3)."""

from datetime import UTC, datetime
from typing import Any
from uuid import UUID

from fastapi.testclient import TestClient

from app.api.deps import get_conexion, get_repositorio, get_xml_service
from app.core.config import Settings
from app.core.errors import (
    BaseXUnavailableError,
    CharacterNotFoundError,
    SlugAlreadyExistsError,
)
from app.models.personaje import (
    Casa,
    Personaje,
    PersonajeNuevo,
    PersonajePatch,
    Ubicacion,
    Varita,
)

IMPORT_ID = UUID("00000000-0000-4000-8000-000000000001")


def personaje(**cambios: Any) -> Personaje:
    """Ficha completa tal y como la devolvería el repositorio."""

    base: dict[str, Any] = {
        "id": 1,
        "slug": "harry-potter",
        "potterdb_id": "3f1c0f9e-0000-4000-8000-000000000001",
        "nombre": "Harry Potter",
        "nombre_original": "Harry Potter",
        "especie": "human",
        "genero": "male",
        "casa": "Gryffindor",
        "rol": "Estudiante",
        "descripcion": "El niño que vivió",
        "patronus": "ciervo",
        "vivo": True,
        "alias": ["The Boy Who Lived"],
        "varita": Varita(madera="Holly", nucleo="Phoenix feather", longitud_cm=27.9),
        "ubicacion": Ubicacion(
            latitud=42.846718,
            longitud=-2.671635,
            nombre_lugar="Vitoria-Gasteiz",
        ),
        "retrato_ref": "media/retratos/harry-potter.jpg",
        "video_ref": None,
        "video_duracion_s": None,
        "import_id": IMPORT_ID,
        "actualizado_en": datetime(2026, 11, 26, 9, 0, tzinfo=UTC),
        "row_hash": "a" * 64,
        "borrado_en": None,
        "campos_editados": [],
    }
    base.update(cambios)
    return Personaje(**base)


class RepositorioFalso:
    """Doble del repositorio: registra lo que la ruta le pide."""

    def __init__(self, *personajes: Personaje) -> None:
        self.personajes = list(personajes) or [personaje()]
        self.filtros: dict[str, Any] = {}
        self.creados: list[tuple[PersonajeNuevo, str | None]] = []
        self.parcheados: list[tuple[str, PersonajePatch, str | None]] = []
        self.borrados: list[str] = []
        self.medios_borrados: list[str] = []

    def listar(self, **filtros: Any) -> list[Personaje]:
        self.filtros = filtros
        desde = int(filtros["desde"])
        limite = int(filtros["limite"])
        return self.personajes[desde : desde + limite]

    def contar(self, **filtros: Any) -> int:
        self.filtros |= filtros
        return len(self.personajes)

    def detalle(self, slug: str) -> Personaje:
        for candidato in self.personajes:
            if candidato.slug == slug:
                return candidato
        raise CharacterNotFoundError(f"No hay personaje con slug «{slug}»")

    def casas(self) -> list[Casa]:
        return [Casa(nombre="Gryffindor", personajes=len(self.personajes))]

    def exigir_casa(self, casa: str) -> None:
        if casa not in {"Gryffindor", "Hufflepuff", "Ravenclaw", "Slytherin"}:
            from app.core.errors import HouseNotFoundError

            raise HouseNotFoundError(f"No existe la casa «{casa}»")

    def crear(self, datos: PersonajeNuevo, *, autor: str | None = None) -> Personaje:
        self.detalle(datos.slug)
        raise SlugAlreadyExistsError()

    def parchear(
        self,
        slug: str,
        cambios: PersonajePatch,
        *,
        autor: str | None = None,
    ) -> Personaje:
        actual = self.detalle(slug)
        self.parcheados.append((slug, cambios, autor))
        return actual.model_copy(update=cambios.model_dump(exclude_unset=True))

    def borrar(self, slug: str) -> Personaje:
        self.borrados.append(slug)
        return self.detalle(slug)

    def borrar_medios(self, slug: str) -> None:
        self.medios_borrados.append(slug)


class RepositorioQueCrea(RepositorioFalso):
    """Alta que sí escribe, para comprobar el 201 y el Location."""

    def crear(self, datos: PersonajeNuevo, *, autor: str | None = None) -> Personaje:
        self.creados.append((datos, autor))
        return personaje(**{"slug": datos.slug, "nombre": datos.nombre})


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


class XmlFalso:
    """Doble de ServicioXml: recuerda los documentos retirados y movidos."""

    def __init__(self) -> None:
        self.borrados: list[str] = []
        self.movidos: list[tuple[str, str | None]] = []
        self.narrativas: list[object] = []
        self.copiados: list[dict[str, object]] = []

    def copiar_claves(self, slug: str, **claves: object) -> bool:
        self.copiados.append({"slug": slug, **claves})
        return True

    def cargar_narrativa(self, ficha: object) -> object:
        from app.models.documento import ResultadoNarrativa

        self.narrativas.append(ficha)
        return ResultadoNarrativa(
            slug=ficha.slug,
            accion="alta",
            coleccion="gryffindor",
        )

    def borrar(self, slug: str) -> int:
        self.borrados.append(slug)
        return 1

    def marcas(self, _slug: str) -> list[object]:
        return []

    def mover(self, slug: str, casa: str | None) -> bool:
        self.movidos.append((slug, casa))
        return True


class XmlCaido(XmlFalso):
    """La capa XML no responde al mover el documento."""

    def mover(self, slug: str, casa: str | None) -> bool:
        raise BaseXUnavailableError()


def preparar(
    client: TestClient,
    repositorio: RepositorioFalso,
    xml: XmlFalso | None = None,
) -> ConexionFalsa:
    """Sustituye repositorio, conexión y capa XML por dobles."""

    conexion = ConexionFalsa()
    overrides = client.app.dependency_overrides
    overrides[get_repositorio] = lambda: repositorio
    overrides[get_conexion] = lambda: conexion
    overrides[get_xml_service] = lambda: xml
    return conexion


# --------------------------------------------------------------------------- #
# Lectura
# --------------------------------------------------------------------------- #


def test_listado_sin_token(client: TestClient) -> None:
    assert client.get("/api/v1/characters").status_code == 401


def test_listado_sin_base_de_datos(client: TestClient, auth_headers: dict[str, str]) -> None:
    respuesta = client.get("/api/v1/characters", headers=auth_headers)

    assert respuesta.status_code == 409
    assert respuesta.json()["code"] == "PERSISTENCE_INCOMPLETE"


def test_listado_pagina_y_devuelve_el_total(
    client: TestClient, auth_headers: dict[str, str]
) -> None:
    repositorio = RepositorioFalso(
        personaje(),
        personaje(slug="ronald-weasley", nombre="Ronald Weasley"),
    )
    preparar(client, repositorio)

    respuesta = client.get(
        "/api/v1/characters?page=2&size=1&house=Gryffindor&q=harr&sort=-nombre",
        headers=auth_headers,
    )

    assert respuesta.status_code == 200
    cuerpo = respuesta.json()
    assert cuerpo["page"] == 2
    assert cuerpo["size"] == 1
    assert cuerpo["total"] == 2
    assert [item["slug"] for item in cuerpo["items"]] == ["ronald-weasley"]
    assert "id" not in cuerpo["items"][0]
    assert repositorio.filtros["casa"] == "Gryffindor"
    assert repositorio.filtros["rol"] is None
    assert repositorio.filtros["q"] == "harr"
    assert repositorio.filtros["desde"] == 1
    assert repositorio.filtros["limite"] == 1
    assert repositorio.filtros["orden"] == "-nombre"


def test_listado_con_size_mayor_de_cien_es_invalido(
    client: TestClient, auth_headers: dict[str, str]
) -> None:
    preparar(client, RepositorioFalso())

    respuesta = client.get("/api/v1/characters?size=101", headers=auth_headers)

    assert respuesta.status_code == 400
    assert respuesta.json()["code"] == "VALIDATION_ERROR"


def test_listado_con_sort_no_permitido_es_invalido(
    client: TestClient, auth_headers: dict[str, str]
) -> None:
    preparar(client, RepositorioFalso())

    respuesta = client.get("/api/v1/characters?sort=precio", headers=auth_headers)

    assert respuesta.status_code == 400
    assert respuesta.json()["code"] == "VALIDATION_ERROR"


def test_detalle_devuelve_la_ficha(client: TestClient, auth_headers: dict[str, str]) -> None:
    preparar(client, RepositorioFalso())

    respuesta = client.get("/api/v1/characters/harry-potter", headers=auth_headers)

    assert respuesta.status_code == 200
    cuerpo = respuesta.json()
    assert cuerpo["slug"] == "harry-potter"
    assert "id" not in cuerpo
    assert cuerpo["varita"]["madera"] == "Holly"
    assert cuerpo["ubicacion"]["nombre_lugar"] == "Vitoria-Gasteiz"


def test_detalle_da_una_url_absoluta_del_retrato(
    client: TestClient, auth_headers: dict[str, str]
) -> None:
    preparar(client, RepositorioFalso())

    cuerpo = client.get("/api/v1/characters/harry-potter", headers=auth_headers).json()

    # `retrato_ref` es una ruta de disco; el móvil necesita una URL que pueda pedir.
    assert cuerpo["retrato_ref"] == "media/retratos/harry-potter.jpg"
    assert cuerpo["retrato_url"] == "http://testserver/api/v1/characters/harry-potter/media/retrato"
    assert cuerpo["video_url"] is None


def test_listado_da_la_url_de_cada_retrato(
    client: TestClient, auth_headers: dict[str, str]
) -> None:
    preparar(client, RepositorioFalso())

    items = client.get("/api/v1/characters", headers=auth_headers).json()["items"]

    assert items[0]["retrato_url"].endswith("/api/v1/characters/harry-potter/media/retrato")


def test_detalle_usa_el_host_publico_del_relevo(
    client: TestClient, auth_headers: dict[str, str]
) -> None:
    preparar(client, RepositorioFalso())

    cuerpo = client.get(
        "/api/v1/characters/harry-potter",
        headers={
            **auth_headers,
            "x-forwarded-host": "coffi-relay.coffi-anuario.workers.dev",
            "x-forwarded-proto": "https",
        },
    ).json()

    # Desde el móvil, 127.0.0.1 no es la API: la URL sale del host por el que llegó.
    assert (
        cuerpo["retrato_url"] == "https://coffi-relay.coffi-anuario.workers.dev"
        "/api/v1/characters/harry-potter/media/retrato"
    )


def test_detalle_inexistente(client: TestClient, auth_headers: dict[str, str]) -> None:
    preparar(client, RepositorioFalso())

    respuesta = client.get("/api/v1/characters/nymphadora-tonks", headers=auth_headers)

    assert respuesta.status_code == 404
    assert respuesta.json()["code"] == "CHARACTER_NOT_FOUND"


def test_detalle_con_slug_invalido(client: TestClient, auth_headers: dict[str, str]) -> None:
    preparar(client, RepositorioFalso())

    respuesta = client.get("/api/v1/characters/Harry%20Potter", headers=auth_headers)

    assert respuesta.status_code == 400
    assert respuesta.json()["code"] == "VALIDATION_ERROR"


def test_casas_devuelve_el_conteo(client: TestClient, auth_headers: dict[str, str]) -> None:
    preparar(client, RepositorioFalso())

    respuesta = client.get("/api/v1/houses", headers=auth_headers)

    assert respuesta.status_code == 200
    assert respuesta.json() == [{"nombre": "Gryffindor", "personajes": 1}]


# --------------------------------------------------------------------------- #
# Escritura
# --------------------------------------------------------------------------- #


def test_alta_devuelve_201_y_location(client: TestClient, auth_headers: dict[str, str]) -> None:
    repositorio = RepositorioQueCrea()
    conexion = preparar(client, repositorio)

    respuesta = client.post(
        "/api/v1/characters",
        json={"slug": "nymphadora-tonks", "nombre": "Nymphadora Tonks"},
        headers=auth_headers,
    )

    assert respuesta.status_code == 201
    assert respuesta.headers["location"] == "/api/v1/characters/nymphadora-tonks"
    assert respuesta.json()["slug"] == "nymphadora-tonks"
    assert "id" not in respuesta.json()
    assert repositorio.creados[0][1] == "desktop"
    assert conexion.commits == 1
    assert conexion.rollbacks == 0


def test_alta_con_slug_repetido(client: TestClient, auth_headers: dict[str, str]) -> None:
    conexion = preparar(client, RepositorioFalso())

    respuesta = client.post(
        "/api/v1/characters",
        json={"slug": "harry-potter", "nombre": "Harry Potter"},
        headers=auth_headers,
    )

    assert respuesta.status_code == 409
    assert respuesta.json()["code"] == "SLUG_ALREADY_EXISTS"
    assert conexion.commits == 0
    assert conexion.rollbacks == 1


def test_alta_con_slug_invalido(client: TestClient, auth_headers: dict[str, str]) -> None:
    preparar(client, RepositorioFalso())

    respuesta = client.post(
        "/api/v1/characters",
        json={"slug": "Harry Potter", "nombre": "Harry Potter"},
        headers=auth_headers,
    )

    assert respuesta.status_code == 400
    assert respuesta.json()["code"] == "VALIDATION_ERROR"


def test_alta_sin_nombre(client: TestClient, auth_headers: dict[str, str]) -> None:
    preparar(client, RepositorioFalso())

    respuesta = client.post(
        "/api/v1/characters",
        json={"slug": "nymphadora-tonks"},
        headers=auth_headers,
    )

    assert respuesta.status_code == 400
    assert respuesta.json()["code"] == "VALIDATION_ERROR"


def test_patch_marca_el_campo_con_el_cliente(
    client: TestClient, auth_headers: dict[str, str]
) -> None:
    repositorio = RepositorioFalso()
    conexion = preparar(client, repositorio)

    respuesta = client.patch(
        "/api/v1/characters/harry-potter",
        json={"nombre": "Harry J. Potter"},
        headers=auth_headers,
    )

    assert respuesta.status_code == 200
    slug, cambios, autor = repositorio.parcheados[0]
    assert slug == "harry-potter"
    assert cambios.nombre == "Harry J. Potter"
    assert autor == "desktop"
    assert conexion.commits == 1


def test_patch_inexistente(client: TestClient, auth_headers: dict[str, str]) -> None:
    conexion = preparar(client, RepositorioFalso())

    respuesta = client.patch(
        "/api/v1/characters/nadie",
        json={"nombre": "Nadie"},
        headers=auth_headers,
    )

    assert respuesta.status_code == 404
    assert respuesta.json()["code"] == "CHARACTER_NOT_FOUND"
    assert conexion.rollbacks == 1


def test_patch_de_casa_mueve_el_documento(client: TestClient, auth_headers: dict[str, str]) -> None:
    repositorio = RepositorioFalso()
    xml = XmlFalso()
    preparar(client, repositorio, xml)

    respuesta = client.patch(
        "/api/v1/characters/harry-potter",
        json={"casa": "Slytherin"},
        headers=auth_headers,
    )

    assert respuesta.status_code == 200
    assert respuesta.json()["casa"] == "Slytherin"
    assert xml.movidos == [("harry-potter", "Slytherin")]


def test_patch_sin_casa_no_toca_el_documento(
    client: TestClient, auth_headers: dict[str, str]
) -> None:
    xml = XmlFalso()
    preparar(client, RepositorioFalso(), xml)

    respuesta = client.patch(
        "/api/v1/characters/harry-potter",
        json={"nombre": "Harry J. Potter"},
        headers=auth_headers,
    )

    assert respuesta.status_code == 200
    assert xml.movidos == []


def test_patch_de_casa_sin_basex_configurado(
    client: TestClient, auth_headers: dict[str, str]
) -> None:
    conexion = preparar(client, RepositorioFalso())

    respuesta = client.patch(
        "/api/v1/characters/harry-potter",
        json={"casa": "Slytherin"},
        headers=auth_headers,
    )

    assert respuesta.status_code == 200
    assert conexion.commits == 1


def test_patch_de_casa_con_basex_caido_revierte_y_devuelve_503(
    client: TestClient, auth_headers: dict[str, str]
) -> None:
    conexion = preparar(client, RepositorioFalso(), XmlCaido())

    respuesta = client.patch(
        "/api/v1/characters/harry-potter",
        json={"casa": "Slytherin"},
        headers=auth_headers,
    )

    assert respuesta.status_code == 503
    assert respuesta.json()["code"] == "BASEX_UNAVAILABLE"
    assert conexion.rollbacks == 1
    assert conexion.commits == 0


def test_borrado_escribe_lapida_y_limpia_capas(
    client: TestClient, auth_headers: dict[str, str]
) -> None:
    repositorio = RepositorioFalso()
    xml = XmlFalso()
    conexion = preparar(client, repositorio, xml)

    respuesta = client.delete("/api/v1/characters/harry-potter", headers=auth_headers)

    assert respuesta.status_code == 204
    assert respuesta.content == b""
    assert repositorio.borrados == ["harry-potter"]
    assert repositorio.medios_borrados == ["harry-potter"]
    assert xml.borrados == ["harry-potter"]
    assert conexion.commits == 1


def test_borrado_sin_basex_configurado(client: TestClient, auth_headers: dict[str, str]) -> None:
    repositorio = RepositorioFalso()
    preparar(client, repositorio)

    respuesta = client.delete("/api/v1/characters/harry-potter", headers=auth_headers)

    assert respuesta.status_code == 204
    assert repositorio.borrados == ["harry-potter"]


def test_borrado_inexistente(client: TestClient, auth_headers: dict[str, str]) -> None:
    conexion = preparar(client, RepositorioFalso())

    respuesta = client.delete("/api/v1/characters/nadie", headers=auth_headers)

    assert respuesta.status_code == 404
    assert respuesta.json()["code"] == "CHARACTER_NOT_FOUND"
    assert conexion.commits == 0


def test_borrado_retira_los_ficheros_del_personaje(
    client: TestClient, auth_headers: dict[str, str], settings: Settings
) -> None:
    preparar(client, RepositorioFalso(), XmlFalso())
    retrato = settings.data_dir / "media" / "retratos" / "harry-potter.jpg"
    retrato.parent.mkdir(parents=True)
    retrato.write_bytes(b"jpg")

    respuesta = client.delete("/api/v1/characters/harry-potter", headers=auth_headers)

    assert respuesta.status_code == 204
    assert not retrato.exists()


def test_borrado_no_toca_ficheros_fuera_de_media(
    client: TestClient, auth_headers: dict[str, str], settings: Settings
) -> None:
    preparar(client, RepositorioFalso(personaje(retrato_ref="../secreto.txt")), XmlFalso())
    fuera = settings.data_dir.parent / "secreto.txt"
    fuera.write_bytes(b"no tocar")

    respuesta = client.delete("/api/v1/characters/harry-potter", headers=auth_headers)

    assert respuesta.status_code == 204
    assert fuera.exists()


# --------------------------------------------------------------------------- #
# Alta con ficha documental, casa y dominio de rol
# --------------------------------------------------------------------------- #


def test_alta_crea_tambien_su_documento_en_basex(
    client: TestClient, auth_headers: dict[str, str]
) -> None:
    xml = XmlFalso()
    preparar(client, RepositorioQueCrea(), xml)

    respuesta = client.post(
        "/api/v1/characters",
        json={"slug": "nymphadora-tonks", "nombre": "Nymphadora Tonks"},
        headers=auth_headers,
    )

    assert respuesta.status_code == 201
    assert len(xml.narrativas) == 1
    assert xml.narrativas[0].slug == "nymphadora-tonks"


def test_alta_con_casa_inexistente_es_404(client: TestClient, auth_headers: dict[str, str]) -> None:
    conexion = preparar(client, RepositorioFalso(), XmlFalso())

    respuesta = client.post(
        "/api/v1/characters",
        json={"slug": "nadie", "nombre": "Nadie", "casa": "Mordor"},
        headers=auth_headers,
    )

    assert respuesta.status_code == 404
    assert respuesta.json()["code"] == "HOUSE_NOT_FOUND"
    assert conexion.rollbacks == 1


def test_listado_normaliza_el_rol_al_dominio_del_anuario(
    client: TestClient, auth_headers: dict[str, str]
) -> None:
    repositorio = RepositorioFalso()
    preparar(client, repositorio)

    respuesta = client.get("/api/v1/characters?role=Estudiante", headers=auth_headers)

    assert respuesta.status_code == 200
    assert repositorio.filtros["rol"] == "alumnado"
