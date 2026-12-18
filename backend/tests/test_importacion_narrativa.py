"""La importación de PotterDB regenera también el documento XML (§4.2.2; une #8 con #12)."""

import json
from typing import Any
from uuid import UUID

import httpx

from app.core.errors import CharacterNotFoundError
from app.models.personaje import FichaFuente, ResultadoUpsert
from app.services.importacion import ServicioImportacion, ejecutar_importacion
from app.services.normalizador import Normalizador
from app.services.xml import ServicioXml
from tests.basex_falso import FIXTURE, BaseXFalso, repo_con
from tests.test_importacion_servicio import ConexionFalsa, ImportadorFalso, pagina
from tests.test_xml_consultas import personaje

IMPORT_ID = UUID("00000000-0000-4000-8000-0000000000dd")


class RepositorioConFilas:
    """Upsert que conserva el slug local y detalle con la casa final de la fila."""

    def __init__(self, casas: dict[str, str | None], vivos: dict[str, bool | None]) -> None:
        self.casas = casas
        self.vivos = vivos
        self.proyectados: list[tuple[str, bool | None]] = []
        self.cerrado: dict[str, Any] | None = None

    def completar_descripcion(self, slug: str, texto: str) -> bool:
        """Sin fichas de la sala en estas pruebas: no cambia nada."""

        return False

    def upsert(self, ficha: FichaFuente, *, import_id: UUID) -> ResultadoUpsert:
        local = "harry-local" if ficha.slug == "harry-potter" else ficha.slug
        return ResultadoUpsert(
            accion="descartado" if ficha.slug == "luna-lovegood" else "alta",
            id=1,
            slug=local,
            potterdb_id=ficha.potterdb_id,
            slug_fuente=ficha.slug,
            slug_cambia=local != ficha.slug,
        )

    def detalle(self, slug: str) -> Any:
        if slug not in self.casas:
            raise CharacterNotFoundError()
        return personaje(slug=slug, casa=self.casas[slug], vivo=self.vivos.get(slug))

    def actualizar_vivo(self, slug: str, vivo: bool | None) -> bool:
        self.proyectados.append((slug, vivo))
        return True

    def cerrar_importacion(self, _import_id: UUID, **datos: Any) -> None:
        self.cerrado = datos

    def finalizar_importacion(self, _import_id: UUID, **_datos: Any) -> None:
        assert self.cerrado is not None
        self.cerrado["estado"] = "ok"

    def importacion(self, _import_id: UUID) -> None:
        return None


def recursos() -> list[dict[str, Any]]:
    return list(json.loads(FIXTURE.read_text(encoding="utf-8"))["data"])


def test_importacion_carga_la_narrativa_con_slug_local_y_casa_final() -> None:
    falso = BaseXFalso()
    servicio = ServicioImportacion(
        ImportadorFalso([pagina(recursos())]),  # type: ignore[arg-type]
        Normalizador(),
        ServicioXml(repo_con(falso)),
    )
    # Harry tiene otro slug local y su casa editada a Hufflepuff; Albus estaba marcado
    # como muerto y sigue estándolo; Luna es una lápida.
    repo = RepositorioConFilas(
        {"harry-local": "Hufflepuff", "albus-dumbledore": "Gryffindor"},
        {"albus-dumbledore": False},
    )
    ejecutar_importacion(servicio, repo, ConexionFalsa(), IMPORT_ID)  # type: ignore[arg-type]

    assert "hufflepuff/harry-local.xml" in falso.docs
    assert "gryffindor/albus-dumbledore.xml" in falso.docs
    assert not any("luna" in ruta for ruta in falso.docs)  # lápida: no se recrea
    assert ("albus-dumbledore", False) in repo.proyectados
    assert ("harry-local", None) not in repo.proyectados  # vivo sin muerte no se toca


def test_sin_basex_la_importacion_sigue_igual() -> None:
    servicio = ServicioImportacion(
        ImportadorFalso([pagina(recursos())]),  # type: ignore[arg-type]
        Normalizador(),
    )
    lote = servicio.descargar(IMPORT_ID)
    assert lote.narrativas == {}
    assert servicio.cargar_narrativa(lote, RepositorioConFilas({}, {})) == {  # type: ignore[arg-type]
        "alta": 0,
        "actualizacion": 0,
        "sin_cambios": 0,
        "errores": 0,
        "conservados": 0,
    }


def test_un_fallo_de_basex_no_deshace_la_importacion() -> None:
    def caido(_peticion: httpx.Request) -> httpx.Response:
        raise httpx.ConnectError("sin BaseX")

    servicio = ServicioImportacion(
        ImportadorFalso([pagina(recursos())]),  # type: ignore[arg-type]
        Normalizador(),
        ServicioXml(repo_con(caido)),
    )
    repo = RepositorioConFilas({"harry-local": "Gryffindor"}, {})
    conexion = ConexionFalsa()
    ejecutar_importacion(servicio, repo, conexion, IMPORT_ID)  # type: ignore[arg-type]
    assert repo.cerrado is not None and repo.cerrado["estado"] == "ok"


def test_fila_sin_detalle_cuenta_como_error() -> None:
    falso = BaseXFalso()
    servicio = ServicioImportacion(
        ImportadorFalso([pagina(recursos())]),  # type: ignore[arg-type]
        Normalizador(),
        ServicioXml(repo_con(falso)),
    )
    lote = servicio.descargar(IMPORT_ID)
    repo = RepositorioConFilas({}, {})
    servicio.consolidar(lote, IMPORT_ID, repo)  # type: ignore[arg-type]
    informe = servicio.cargar_narrativa(lote, repo)  # type: ignore[arg-type]
    assert informe["errores"] == len(lote.consolidados) and informe["alta"] == 0


def test_error_inesperado_tras_confirmar_se_registra(monkeypatch: Any) -> None:
    servicio = ServicioImportacion(
        ImportadorFalso([pagina(recursos())]),  # type: ignore[arg-type]
        Normalizador(),
        ServicioXml(repo_con(BaseXFalso())),
    )

    def roto(*_: Any) -> dict[str, int]:
        raise RuntimeError("fallo")

    monkeypatch.setattr(servicio, "cargar_narrativa", roto)
    conexion = ConexionFalsa()
    repo = RepositorioConFilas({}, {})
    ejecutar_importacion(servicio, repo, conexion, IMPORT_ID)  # type: ignore[arg-type]
    assert repo.cerrado is not None
