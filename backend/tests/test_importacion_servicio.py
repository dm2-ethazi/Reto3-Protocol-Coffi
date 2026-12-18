"""Orquestación de la importación (#8): lote, contadores, transacción y cerrojo."""

import json
import logging
from collections.abc import Iterator
from datetime import UTC, datetime
from pathlib import Path
from typing import Any
from uuid import UUID

import pytest

from app.core.errors import PotterDbUnavailableError
from app.models.importacion import InformeImportacion, LoteImportacion
from app.models.personaje import FichaFuente, ResultadoUpsert
from app.services.importacion import ServicioImportacion, ejecutar_importacion
from app.services.normalizador import Normalizador
from app.services.potterdb import PaginaCruda

IMPORT_ID = UUID("00000000-0000-4000-8000-0000000000cc")
FIXTURE = Path(__file__).parent / "fixtures" / "potterdb_pagina.json"


class ImportadorFalso:
    """Sirve páginas preparadas y recuerda si se confirmó y se cerró."""

    def __init__(self, paginas: list[PaginaCruda], error: Exception | None = None) -> None:
        self._paginas = paginas
        self._error = error
        self.confirmado = False
        self.cerrado = False

    def paginas(self, _import_id: UUID) -> Iterator[PaginaCruda]:
        if self._error is not None:
            raise self._error
        yield from self._paginas

    def confirmar(self) -> None:
        self.confirmado = True

    def cerrar(self) -> None:
        self.cerrado = True


class RepositorioFalso:
    """Devuelve las acciones preparadas y guarda lo que le piden cerrar."""

    def __init__(self, acciones: list[str] | None = None, *, falla_al_marcar: bool = False) -> None:
        self._acciones = list(acciones or [])
        self.falla_al_marcar = falla_al_marcar
        self.cerrado: dict[str, Any] | None = None
        self.marcado: UUID | None = None
        self.codigo: str | None = None

    def completar_descripcion(self, slug: str, texto: str) -> bool:
        """Sin fichas de la sala en estas pruebas: no cambia nada."""

        return False

    def upsert(self, ficha: FichaFuente, *, import_id: UUID) -> ResultadoUpsert:
        accion = self._acciones.pop(0) if self._acciones else "alta"
        return ResultadoUpsert(
            accion=accion,  # type: ignore[arg-type]
            id=1,
            slug=ficha.slug,
            potterdb_id=ficha.potterdb_id,
            slug_fuente=ficha.slug,
            slug_cambia=False,
            campos_conservados=["nombre"] if accion == "actualizacion" else [],
        )

    def cerrar_importacion(self, _import_id: UUID, **datos: Any) -> None:
        self.cerrado = datos

    def marcar_error(self, import_id: UUID, error: str = "INTERNAL_ERROR") -> None:
        if self.falla_al_marcar:
            raise RuntimeError("la base tampoco responde")
        self.marcado = import_id
        self.codigo = error

    def importacion(self, _import_id: UUID) -> InformeImportacion | None:
        return InformeImportacion(
            import_id=IMPORT_ID,
            estado="ok",
            iniciada_en=datetime(2026, 12, 1, 9, 0, tzinfo=UTC),
        )


class ConexionFalsa:
    """Solo cuentan los commits y los rollbacks."""

    def __init__(self) -> None:
        self.commits = 0
        self.rollbacks = 0

    def cursor(self) -> Any:
        raise AssertionError("el repositorio falso no usa cursores")

    def commit(self) -> None:
        self.commits += 1

    def rollback(self) -> None:
        self.rollbacks += 1


def recursos() -> list[dict[str, Any]]:
    datos: dict[str, Any] = json.loads(FIXTURE.read_text(encoding="utf-8"))
    return list(datos["data"])


def pagina(crudos: list[dict[str, Any]], *, sin_cambios: bool = False) -> PaginaCruda:
    return PaginaCruda(numero=1, sha256="a" * 64, recursos=crudos, sin_cambios=sin_cambios)


def fichas(cantidad: int) -> list[FichaFuente]:
    normalizador = Normalizador()
    return [ficha for ficha in map(normalizador.ficha, recursos()[:cantidad]) if ficha is not None]


def test_descargar_normaliza_y_cuenta_los_descartes() -> None:
    servicio = ServicioImportacion(
        ImportadorFalso([pagina(recursos()), pagina(recursos()[:2], sin_cambios=True)]),
        Normalizador(),
    )

    lote = servicio.descargar(IMPORT_ID)

    assert lote.paginas == 2
    assert lote.paginas_sin_cambios == 1
    assert lote.descartes == 2  # el personaje sin nombre y el que no es docente
    # La página sin cambios también se procesa: `upsert` la deja igual y así una
    # reimportación rellena los retratos que falten.
    assert [ficha.slug for ficha in lote.fichas] == [
        "harry-potter",
        "albus-dumbledore",
        "luna-lovegood",
        "harry-potter",
        "albus-dumbledore",
    ]


def test_consolidar_cuenta_altas_actualizaciones_y_lapidas() -> None:
    repo = RepositorioFalso(["alta", "actualizacion", "descartado"])
    servicio = ServicioImportacion(ImportadorFalso([]), Normalizador())
    lote = LoteImportacion(paginas=2, descartes=1, fichas=fichas(3))

    servicio.consolidar(lote, IMPORT_ID, repo)

    assert repo.cerrado is not None
    assert repo.cerrado["paginas"] == 2
    assert repo.cerrado["altas"] == 1
    assert repo.cerrado["actualizaciones"] == 1
    assert repo.cerrado["lapidas"] == 1
    assert repo.cerrado["conservados_por_edicion"] == 1
    assert repo.cerrado["descartes"] == 1
    assert repo.cerrado["estado"] == "ok"


def test_ejecutar_importacion_confirma_y_cierra_el_informe() -> None:
    importador = ImportadorFalso([pagina(recursos())])
    servicio = ServicioImportacion(importador, Normalizador())
    repo = RepositorioFalso()
    conexion = ConexionFalsa()

    informe = ejecutar_importacion(servicio, repo, conexion, IMPORT_ID)

    assert informe is not None and informe.estado == "ok"
    assert conexion.commits == 1 and conexion.rollbacks == 0
    assert importador.confirmado is True
    assert importador.cerrado is True
    assert repo.codigo is None


def test_fallo_de_potterdb_revierte_y_marca_el_informe_en_error() -> None:
    importador = ImportadorFalso([], error=PotterDbUnavailableError())
    servicio = ServicioImportacion(importador, Normalizador())
    repo = RepositorioFalso()
    conexion = ConexionFalsa()

    with pytest.raises(PotterDbUnavailableError):
        ejecutar_importacion(servicio, repo, conexion, IMPORT_ID)

    assert conexion.rollbacks == 1
    assert repo.marcado == IMPORT_ID
    assert repo.codigo == "POTTERDB_UNAVAILABLE"
    assert conexion.commits == 1  # el UPDATE que deja el informe en error
    assert importador.confirmado is False
    assert importador.cerrado is True


def test_si_tampoco_se_puede_marcar_el_error_queda_registrado(
    caplog: pytest.LogCaptureFixture,
) -> None:
    importador = ImportadorFalso([], error=PotterDbUnavailableError())
    servicio = ServicioImportacion(importador, Normalizador())
    repo = RepositorioFalso(falla_al_marcar=True)
    conexion = ConexionFalsa()
    caplog.set_level(logging.ERROR, logger="anuario.importacion")

    with pytest.raises(PotterDbUnavailableError):
        ejecutar_importacion(servicio, repo, conexion, IMPORT_ID)

    assert "importacion_sin_marcar" in caplog.text
