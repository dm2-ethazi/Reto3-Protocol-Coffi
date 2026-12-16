"""El documento XML sigue al nombre y los alias de PostgreSQL (§4.4), con el doble de BaseX."""

from typing import Any

import httpx
import pytest
from fastapi.testclient import TestClient

from app.core.config import Settings
from app.models.personaje import CampoEditado, Personaje
from app.services.importacion import ServicioImportacion
from app.services.normalizador import Normalizador
from app.services.xml import ServicioXml
from tests.basex_falso import BaseXFalso, repo_con
from tests.test_capas_y_restauracion import (
    IMPORT_ID,
    RESTORE,
    Repo,
    documento_editado,
    guardar_evidencia,
    harry,
    preparar,
    recursos,
)
from tests.test_characters_api import personaje
from tests.test_importacion_servicio import ImportadorFalso, pagina

PATCH = "/api/v1/characters/harry-potter"


class RepoPatch(Repo):
    def exigir_casa(self, _casa: str) -> None:
        return None

    def parchear(self, slug: str, cambios: Any, *, autor: str | None = None) -> Personaje:
        self.filas[slug] = self.filas[slug].model_copy(
            update=cambios.model_dump(exclude_unset=True)
        )
        return self.filas[slug]


def documento(xml: ServicioXml) -> Any:
    abierto = xml.abrir("harry-potter")
    assert abierto is not None
    return abierto


@pytest.mark.parametrize(
    ("cuerpo", "coleccion"),
    [
        ({"nombre": "Harry J. Potter"}, "slytherin"),
        ({"alias": ["El Elegido"]}, "slytherin"),
        ({"nombre": "Harry J. Potter", "casa": "Ravenclaw"}, "ravenclaw"),
    ],
)
def test_patch_copia_nombre_y_alias_sin_tocar_las_marcas(
    client: TestClient, auth_headers: dict[str, str], cuerpo: dict[str, Any], coleccion: str
) -> None:
    basex = BaseXFalso()
    xml = documento_editado(basex, familia="Padrino", resena="Mía")
    antes = documento(xml)[1]
    repo = RepoPatch(personaje(casa="Slytherin", alias=list(antes.alias)))
    conexion = preparar(client, repo, xml)

    respuesta = client.patch(PATCH, headers=auth_headers, json=cuerpo)

    assert respuesta.status_code == 200, respuesta.text
    ruta, despues = documento(xml)
    assert ruta == f"{coleccion}/harry-potter.xml"
    assert list(basex.docs) == [ruta]
    assert despues.nombre == repo.filas["harry-potter"].nombre
    assert despues.alias == repo.filas["harry-potter"].alias
    assert despues.control == antes.control
    assert (despues.familia, despues.resena) == (["Padrino"], "Mía")
    assert conexion.commits == 1


def test_patch_de_nombre_con_basex_caido_no_deja_postgres_a_medias(
    client: TestClient, auth_headers: dict[str, str]
) -> None:
    def caido(_peticion: httpx.Request) -> httpx.Response:
        raise httpx.ConnectError("sin BaseX")

    conexion = preparar(client, RepoPatch(personaje()), ServicioXml(repo_con(caido)))

    respuesta = client.patch(PATCH, headers=auth_headers, json={"nombre": "Otro"})

    assert respuesta.status_code == 503
    assert respuesta.json()["code"] == "BASEX_UNAVAILABLE"
    assert (conexion.commits, conexion.rollbacks) == (0, 1)


def test_patch_de_nombre_sin_ficha_documental(
    client: TestClient, auth_headers: dict[str, str]
) -> None:
    basex = BaseXFalso()
    preparar(client, RepoPatch(personaje()), ServicioXml(repo_con(basex)))

    respuesta = client.patch(PATCH, headers=auth_headers, json={"nombre": "Otro"})

    assert respuesta.status_code == 200
    assert basex.docs == {}


def test_restaurar_nombre_y_alias_refresca_la_copia(
    client: TestClient, auth_headers: dict[str, str], settings: Settings
) -> None:
    guardar_evidencia(settings, recursos())
    basex = BaseXFalso()
    xml = documento_editado(basex, familia="Padrino")
    marcas = [CampoEditado(campo="nombre"), CampoEditado(campo="alias")]
    editado = personaje(casa="Slytherin", nombre="Otro", alias=["Apodo"], campos_editados=marcas)
    xml.copiar_claves("harry-potter", nombre="Otro", alias=["Apodo"], casa="Slytherin", mover=False)
    control = documento(xml)[1].control
    preparar(client, Repo(editado), xml)

    respuesta = client.post(RESTORE, headers=auth_headers, json={"campos": ["nombre", "alias"]})

    assert respuesta.status_code == 200, respuesta.text
    fuente = Normalizador().ficha(harry())
    assert fuente is not None
    ruta, despues = documento(xml)
    assert (despues.nombre, despues.alias) == (fuente.nombre, fuente.alias)
    assert ruta == "slytherin/harry-potter.xml"
    assert despues.control == control


def test_reimportar_no_devuelve_al_xml_el_nombre_de_la_fuente() -> None:
    basex = BaseXFalso()
    xml = ServicioXml(repo_con(basex))
    servicio = ServicioImportacion(
        ImportadorFalso([pagina([harry()])]),  # type: ignore[arg-type]
        Normalizador(),
        xml,
    )
    lote = servicio.descargar(IMPORT_ID)
    lote.consolidados = [("harry-potter", lote.fichas[0].potterdb_id)]

    servicio.cargar_narrativa(lote, Repo(personaje(nombre="Harry J. Potter", alias=["Apodo"])))  # type: ignore[arg-type]

    despues = documento(xml)[1]
    assert (despues.nombre, despues.alias) == ("Harry J. Potter", ["Apodo"])
