"""verify, reconcile y rebuild contra PostgreSQL 16 y BaseX 11 reales (T-14, T-34, T-35).

Necesita POSTGRES_TEST_URL y BASEX_TEST_URL. Borra y recrea la base `anuario` de BaseX y
vacía personaje y medio de PostgreSQL: no lo lances contra la base de la demo.
"""

import os
from collections.abc import Iterator
from pathlib import Path
from typing import Any
from urllib.parse import urlsplit

import httpx
import psycopg
import pytest
from psycopg.rows import dict_row

from app.core.config import Settings
from app.models.personaje import PersonajeNuevo, PersonajePatch
from app.repositories.basex import XSD_POR_DEFECTO, RepositorioBaseX
from app.repositories.postgres import RepositorioPostgres
from app.services.persistencia import abrir_postgres, crear_servicio_persistencia
from app.services.snapshots import crear_servicio_anr1
from app.services.xml import FichaNarrativa, FuenteBaseX, ServicioXml

SQL_DIR = Path(__file__).parents[2] / "sql"


@pytest.fixture
def entorno(tmp_path: Path) -> Iterator[dict[str, Any]]:
    dsn = os.environ.get("POSTGRES_TEST_URL")
    url = os.environ.get("BASEX_TEST_URL")
    if not dsn or not url:
        pytest.skip("Define POSTGRES_TEST_URL y BASEX_TEST_URL para la prueba de persistencia")
    with psycopg.connect(dsn, autocommit=True) as conexion:
        for ruta in sorted(SQL_DIR.glob("[0-9][0-9][0-9]_*.sql")):
            conexion.execute(ruta.read_text(encoding="utf-8"))
        conexion.execute("DELETE FROM medio")
        conexion.execute("DELETE FROM personaje")
    partes = urlsplit(url)
    cliente = httpx.Client(
        base_url=f"{partes.scheme}://{partes.hostname}:{partes.port or 8984}",
        auth=(partes.username or "admin", partes.password or ""),
    )
    basex = RepositorioBaseX(cliente, XSD_POR_DEFECTO.read_text(encoding="utf-8"))
    basex.consultar("if (db:exists('anuario')) then db:drop('anuario') else ()")
    settings = Settings(data_dir=tmp_path / "data", log_dir=tmp_path / "logs", database_url=dsn)
    anr1 = crear_servicio_anr1(settings, [FuenteBaseX(basex)])
    yield {
        "dsn": dsn,
        "basex": basex,
        "xml": ServicioXml(basex),
        "servicio": crear_servicio_persistencia(settings, basex, anr1),
        "settings": settings,
    }
    cliente.close()
    with psycopg.connect(dsn, autocommit=True) as conexion:
        conexion.execute("DELETE FROM medio")
        conexion.execute("DELETE FROM personaje")


def _sql(dsn: str, consulta: str) -> list[dict[str, Any]]:
    with psycopg.connect(dsn, row_factory=dict_row) as conexion:
        cursor = conexion.execute(consulta)
        filas = cursor.fetchall() if cursor.description else []
        conexion.commit()
        return filas


def test_verify_reconcile_rebuild_reales(entorno: dict[str, Any]) -> None:
    dsn, xml, servicio = entorno["dsn"], entorno["xml"], entorno["servicio"]
    with psycopg.connect(dsn, row_factory=dict_row) as conexion:
        repo = RepositorioPostgres(conexion)
        for slug, nombre, casa in (
            ("harry-potter", "Harry Potter", "Gryffindor"),
            ("luna-lovegood", "Luna Lovegood", "Ravenclaw"),
            ("neville-longbottom", "Neville Longbottom", "Gryffindor"),
        ):
            repo.crear(PersonajeNuevo(slug=slug, nombre=nombre, casa=casa))
        conexion.commit()
    xml.cargar_narrativa(
        FichaNarrativa(
            slug="harry-potter", casa="Gryffindor", nombre="Harry Potter", muerte="Nunca"
        )
    )
    xml.cargar_narrativa(
        FichaNarrativa(slug="luna-lovegood", casa="Ravenclaw", nombre="Luna Lovegood")
    )

    # T-14: Neville no tiene documento y Harry tiene muerte pero vivo no es false.
    informe = servicio.verificar()
    tipos = sorted((i.tipo, i.slug) for i in informe.incidencias)
    assert tipos == [
        ("documento_ausente", "neville-longbottom"),
        ("vivo_desfasado", "harry-potter"),
    ]

    informe = servicio.reconciliar()
    assert informe.incidencias == [] and len(informe.corregidas) == 2
    assert xml.documento("neville-longbottom")[0] == "gryffindor"
    vivo = _sql(dsn, "SELECT vivo FROM personaje WHERE slug = 'harry-potter'")
    assert vivo == [{"vivo": False}]

    # T-35: cambiar la casa desde el CRUD mueve el documento y verify lo confirma.
    with psycopg.connect(dsn, row_factory=dict_row) as conexion:
        RepositorioPostgres(conexion).parchear("luna-lovegood", PersonajePatch(casa="Hufflepuff"))
        xml.mover("luna-lovegood", "Hufflepuff")
        conexion.commit()
    assert servicio.verificar().incidencias == []

    # T-34: un personaje borrado no cuenta y reconcile no lo recrea.
    with psycopg.connect(dsn, row_factory=dict_row) as conexion:
        RepositorioPostgres(conexion).borrar("neville-longbottom")
        conexion.commit()
    xml.borrar("neville-longbottom")
    assert servicio.reconciliar().corregidas == []
    assert entorno["basex"].buscar("neville-longbottom") is None

    # Medio sin huella: reconcile la rellena sin tocar una existente.
    fichero = entorno["settings"].media_dir / "harry-potter" / "retrato.jpg"
    fichero.parent.mkdir(parents=True)
    fichero.write_bytes(b"jpeg")
    _sql(
        dsn,
        "INSERT INTO medio (slug, tipo, ruta) VALUES ('harry-potter', 'retrato', "
        "'media/harry-potter/retrato.jpg')",
    )
    assert [i.tipo for i in servicio.verificar().incidencias] == ["medio_sin_huella"]
    assert servicio.reconciliar().incidencias == []
    medio = _sql(dsn, "SELECT bytes, sha256 FROM medio")[0]
    assert medio["bytes"] == 4 and len(medio["sha256"]) == 64

    # rebuild: snapshot nuevo con las cuatro tablas, los documentos y el medio.
    informe = servicio.reconstruir()
    assert informe.snapshot_id and informe.revisados.documentos == 2
    assert informe.revisados.medios == 1
    assert servicio.verificar().revisados.snapshot == informe.snapshot_id

    # abrir_postgres revierte lo que no se confirma.
    with abrir_postgres(dsn)() as pg:
        pg.actualizar_vivo("luna-lovegood", False)
    assert _sql(dsn, "SELECT vivo FROM personaje WHERE slug = 'luna-lovegood'") == [{"vivo": None}]
