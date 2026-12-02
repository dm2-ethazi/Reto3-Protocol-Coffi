"""verify, reconcile y rebuild (contrato §4.6 y §4.7, issue #15; T-14 y T-34)."""

import hashlib
import json
from collections.abc import Iterator
from contextlib import contextmanager
from datetime import UTC, datetime
from pathlib import Path
from typing import Any

import pytest

from app.cli import persistencia as cli
from app.core.config import Settings
from app.core.errors import PersistenceIncompleteError, PersistenceRunNotFoundError
from app.models.persistencia import EstadoRun, IdentidadFila
from app.repositories.basex import RepositorioBaseX
from app.repositories.xml_documento import desde_xml
from app.services.persistencia import ServicioPersistencia, crear_servicio_persistencia
from app.services.snapshots import ServicioAnr1, crear_servicio_anr1
from app.services.xml import FuenteBaseX, ServicioXml, ficha_desde_potterdb
from tests.basex_falso import FIXTURE, BaseXFalso, repo_con

PDB = {
    "harry-potter": "9e3f7ce4-b9a7-4244-b709-dae5c1f1d4a8",
    "albus-dumbledore": "c3b1f9a4-90bf-4e5c-9a3e-6a2c3f0a6f1b",
    "luna-lovegood": "0a4d5f3e-2b6c-4d7e-8f90-1a2b3c4d5e6f",
}


def fila(slug: str, **cambios: Any) -> IdentidadFila:
    datos: dict[str, Any] = {
        "slug": slug,
        "casa": "Gryffindor",
        "potterdb_id": PDB.get(slug),
        "nombre": slug.replace("-", " ").title(),
        "alias": [],
        "vivo": None,
        "campos_editados": [],
        "borrado": False,
    }
    datos.update(cambios)
    return IdentidadFila(**datos)


class FilasFalsas:
    def __init__(self) -> None:
        self.filas = [
            fila("harry-potter"),
            fila("albus-dumbledore", vivo=False),
            fila("luna-lovegood", casa="Ravenclaw"),
        ]
        self.medios: list[dict[str, Any]] = []
        self.vivos: list[tuple[str, bool | None]] = []
        self.completados: list[tuple[str, str, str, int]] = []
        self.commits = 0

    def identidades(self) -> list[IdentidadFila]:
        return list(self.filas)

    def todos_medios(self) -> list[dict[str, Any]]:
        return [dict(m) for m in self.medios]

    def actualizar_vivo(self, slug: str, vivo: bool | None) -> bool:
        self.vivos.append((slug, vivo))
        self.filas = [
            f.model_copy(update={"vivo": vivo}) if f.slug == slug else f for f in self.filas
        ]
        return True

    def completar_medio(self, slug: str, tipo: str, *, sha256: str, bytes_: int) -> bool:
        self.completados.append((slug, tipo, sha256, bytes_))
        for medio in self.medios:
            if medio["slug"] == slug and medio["tipo"] == tipo:
                medio["sha256"] = medio["sha256"] or sha256
                medio["bytes"] = medio["bytes"] if medio["bytes"] is not None else bytes_
        return True

    def commit(self) -> None:
        self.commits += 1


@pytest.fixture
def settings(tmp_path: Path) -> Settings:
    return Settings(data_dir=tmp_path / "data", log_dir=tmp_path / "logs")


@pytest.fixture
def falso() -> BaseXFalso:
    falso = BaseXFalso()
    servicio = ServicioXml(repo_con(falso))
    for recurso in json.loads(FIXTURE.read_text(encoding="utf-8"))["data"]:
        ficha = ficha_desde_potterdb(recurso)
        if ficha is not None:
            servicio.cargar_narrativa(ficha)
    return falso


@pytest.fixture
def repo(falso: BaseXFalso) -> RepositorioBaseX:
    return repo_con(falso)


@pytest.fixture
def pg() -> FilasFalsas:
    return FilasFalsas()


@pytest.fixture
def anr1(settings: Settings, repo: RepositorioBaseX) -> ServicioAnr1:
    return crear_servicio_anr1(settings, [FuenteBaseX(repo)])


@pytest.fixture
def servicio(
    settings: Settings, repo: RepositorioBaseX, pg: FilasFalsas, anr1: ServicioAnr1
) -> ServicioPersistencia:
    @contextmanager
    def abrir() -> Iterator[FilasFalsas]:
        yield pg

    return ServicioPersistencia(
        basex=repo,
        abrir_postgres=abrir,
        anr1=anr1,
        data_dir=settings.data_dir,
        media_dir=settings.media_dir,
        runs_dir=settings.persistence_dir,
    )


def tipos(informe: Any) -> list[tuple[str, str | None]]:
    return sorted((i.tipo, i.slug) for i in informe.incidencias)


def medio(settings: Settings, nombre: str, contenido: bytes) -> str:
    ruta = settings.media_dir / nombre
    ruta.parent.mkdir(parents=True, exist_ok=True)
    ruta.write_bytes(contenido)
    return hashlib.sha256(contenido).hexdigest()


# --- verify --------------------------------------------------------------------------------


def test_verify_coherente_solo_ve_el_huerfano_sin_fila(servicio: ServicioPersistencia) -> None:
    informe = servicio.verificar()
    # Garrick está en BaseX pero no en PostgreSQL.
    assert tipos(informe) == [("documento_huerfano", "garrick-ollivander")]
    assert informe.revisados.personajes_vivos == 3 and informe.revisados.documentos == 4


def test_verify_t14_documento_borrado_por_fuera(
    servicio: ServicioPersistencia, falso: BaseXFalso
) -> None:
    del falso.docs["ravenclaw/luna-lovegood.xml"]
    assert ("documento_ausente", "luna-lovegood") in tipos(servicio.verificar())


def test_verify_coleccion_potterdb_marcas_y_vivo(
    servicio: ServicioPersistencia, pg: FilasFalsas
) -> None:
    pg.filas = [
        fila("harry-potter", casa="Slytherin", potterdb_id="otro", campos_editados=["familia"]),
        fila("albus-dumbledore", vivo=None),
        fila("luna-lovegood", casa="Ravenclaw", vivo=False),
        fila("garrick-ollivander", casa=None, potterdb_id=None, borrado=True),
    ]
    informe = servicio.verificar()
    assert tipos(informe) == [
        ("coleccion_incorrecta", "harry-potter"),
        ("documento_huerfano", "garrick-ollivander"),
        ("marca_en_dos_almacenes", "harry-potter"),
        ("potterdb_distinto", "harry-potter"),
        ("vivo_desfasado", "albus-dumbledore"),
        ("vivo_desfasado", "luna-lovegood"),
    ]
    huerfano = next(i for i in informe.incidencias if i.tipo == "documento_huerfano")
    assert "borrado" in huerfano.detalle
    assert informe.revisados.personajes_borrados == 1


def test_verify_t34_borrado_no_cuenta(servicio: ServicioPersistencia, pg: FilasFalsas) -> None:
    pg.filas.append(fila("neville-longbottom", borrado=True))
    assert ("documento_ausente", "neville-longbottom") not in tipos(servicio.verificar())


def test_verify_duplicado_e_ilegible(servicio: ServicioPersistencia, falso: BaseXFalso) -> None:
    falso.docs["slytherin/harry-potter.xml"] = falso.docs["gryffindor/harry-potter.xml"]
    falso.docs["ravenclaw/luna-lovegood.xml"] = "<personaje slug='luna-lovegood'/>"
    t = tipos(servicio.verificar())
    assert ("documento_duplicado", "harry-potter") in t
    assert ("documento_ilegible", "luna-lovegood") in t


def test_verify_medios(servicio: ServicioPersistencia, pg: FilasFalsas, settings: Settings) -> None:
    sha = medio(settings, "harry-potter/retrato.jpg", b"jpeg")
    medio(settings, "huerfano.png", b"png")
    medio(settings, ".subida.tmp", b"a medias")
    medio(settings, "luna-lovegood/retrato.jpg", b"cambiado")
    pg.medios = [
        {
            "slug": "harry-potter",
            "tipo": "retrato",
            "ruta": "media/harry-potter/retrato.jpg",
            "sha256": sha,
            "bytes": 4,
        },
        {
            "slug": "luna-lovegood",
            "tipo": "retrato",
            "ruta": "luna-lovegood/retrato.jpg",
            "sha256": "0" * 64,
            "bytes": 8,
        },
        {
            "slug": "luna-lovegood",
            "tipo": "video",
            "ruta": "luna-lovegood/video.mp4",
            "sha256": None,
            "bytes": None,
        },
        {
            "slug": "albus-dumbledore",
            "tipo": "retrato",
            "ruta": "../../etc/passwd",
            "sha256": None,
            "bytes": None,
        },
        {"slug": "albus-dumbledore", "tipo": "video", "ruta": None, "sha256": None, "bytes": None},
    ]
    informe = servicio.verificar()
    t = tipos(informe)
    assert ("medio_checksum_distinto", "luna-lovegood") in t
    assert ("medio_sin_fichero", "luna-lovegood") in t
    assert ("medio_fuera_de_media", "albus-dumbledore") in t
    assert ("medio_sin_fichero", "albus-dumbledore") in t
    assert ("medio_huerfano", None) in t
    assert not any(
        i.slug == "harry-potter" and i.tipo.startswith("medio") for i in informe.incidencias
    )
    assert informe.revisados.ficheros == 3  # el temporal no cuenta


def test_verify_snapshot(
    servicio: ServicioPersistencia, anr1: ServicioAnr1, settings: Settings, pg: FilasFalsas
) -> None:
    medio(settings, "harry-potter/retrato.jpg", b"jpeg")
    anr1.exportar("20261202T080000Z-abcdef")
    informe = servicio.verificar()
    assert informe.revisados.snapshot == "20261202T080000Z-abcdef"
    # El retrato está en el snapshot y en disco, pero no tiene fila en medio.
    assert ("snapshot_medio_sin_registro", None) in tipos(informe)
    ruta = anr1.ruta("20261202T080000Z-abcdef")
    datos = bytearray(ruta.read_bytes())
    datos[40] ^= 0xFF
    ruta.write_bytes(bytes(datos))
    assert ("snapshot_corrupto", None) in tipos(servicio.verificar())
    ruta.write_bytes(b"ANR1 roto")
    assert ("snapshot_corrupto", None) in tipos(servicio.verificar())


# --- reconcile -----------------------------------------------------------------------------


def test_reconcile_crea_lo_ausente_sin_tocar_lo_demas(
    servicio: ServicioPersistencia, falso: BaseXFalso, pg: FilasFalsas, settings: Settings
) -> None:
    del falso.docs["ravenclaw/luna-lovegood.xml"]
    harry = falso.docs["gryffindor/harry-potter.xml"]
    pg.filas = [
        fila("harry-potter"),
        fila("albus-dumbledore", vivo=None),
        fila("luna-lovegood", casa="Ravenclaw", alias=["Loony", "Loony", " "]),
        fila("neville-longbottom", borrado=True),
    ]
    contenido = b"video"
    medio(settings, "luna-lovegood/video.mp4", contenido)
    pg.medios = [
        {
            "slug": "luna-lovegood",
            "tipo": "video",
            "ruta": "luna-lovegood/video.mp4",
            "sha256": None,
            "bytes": None,
        }
    ]

    informe = servicio.reconciliar()

    assert sorted((i.tipo, i.slug) for i in informe.corregidas) == [
        ("documento_ausente", "luna-lovegood"),
        ("medio_sin_huella", "luna-lovegood"),
        ("vivo_desfasado", "albus-dumbledore"),
    ]
    luna = desde_xml(falso.docs["ravenclaw/luna-lovegood.xml"])
    assert luna.alias == ["Loony"] and luna.resena is None and luna.control == []
    assert luna.nacimiento is None  # sin datos locales: la narrativa la trae la importación
    assert falso.docs["gryffindor/harry-potter.xml"] == harry  # lo existente no se toca
    assert not any(r.endswith("neville-longbottom.xml") for r in falso.docs)  # lápida
    assert "sin-casa/garrick-ollivander.xml" in falso.docs  # no borra a ciegas
    assert pg.vivos == [("albus-dumbledore", False)]
    assert pg.completados == [
        ("luna-lovegood", "video", hashlib.sha256(contenido).hexdigest(), len(contenido))
    ]
    assert pg.commits == 1
    assert tipos(informe) == [("documento_huerfano", "garrick-ollivander")]


def test_reconcile_no_crea_si_la_casa_no_existe(
    servicio: ServicioPersistencia, falso: BaseXFalso, pg: FilasFalsas
) -> None:
    del falso.docs["ravenclaw/luna-lovegood.xml"]
    pg.filas[2] = fila("luna-lovegood", casa="Durmstrang")
    informe = servicio.reconciliar()
    assert ("documento_ausente", "luna-lovegood") in tipos(informe)


# --- rebuild -------------------------------------------------------------------------------


def test_rebuild_regenera_y_verifica_el_snapshot(
    servicio: ServicioPersistencia, falso: BaseXFalso, settings: Settings
) -> None:
    antes = dict(falso.docs)
    medio(settings, "harry-potter/retrato.jpg", b"jpeg")
    informe = servicio.reconstruir()
    assert informe.snapshot_id is not None
    assert informe.revisados.documentos == 4 and informe.revisados.medios == 1
    assert falso.docs == antes  # nunca reescribe documentos


def test_rebuild_con_maestro_incompleto(servicio: ServicioPersistencia, pg: FilasFalsas) -> None:
    pg.filas = [fila("harry-potter", casa="Durmstrang")]
    with pytest.raises(PersistenceIncompleteError):
        servicio.reconstruir()
    pg.filas = [fila("harry-potter", borrado=True)]
    with pytest.raises(PersistenceIncompleteError):
        servicio.reconstruir()


# --- precondiciones, estado de los runs y CLI ----------------------------------------------


def test_precondiciones(settings: Settings, anr1: ServicioAnr1, repo: RepositorioBaseX) -> None:
    sin_nada = crear_servicio_persistencia(settings, None, anr1)
    with pytest.raises(PersistenceIncompleteError):
        sin_nada.comprobar("rebuild")
    with pytest.raises(PersistenceIncompleteError):
        sin_nada.verificar()
    sin_basex = crear_servicio_persistencia(
        settings.model_copy(update={"database_url": "postgresql://x@127.0.0.1:1/x"}), None, anr1
    )
    sin_basex.comprobar("rebuild")
    with pytest.raises(PersistenceIncompleteError):
        sin_basex.comprobar("verify")


def test_lanzar_registra_ok_y_error(servicio: ServicioPersistencia, pg: FilasFalsas) -> None:
    estado = EstadoRun(
        run_id="20261202T080000Z-000001",
        modo="verify",
        estado="en_curso",
        iniciado_en=datetime.now(UTC),
    )
    final = servicio.lanzar(estado)
    assert final.estado == "ok" and final.informe is not None
    assert servicio.estado(final.run_id).informe == final.informe

    pg.filas = []
    error = servicio.lanzar(
        estado.model_copy(update={"run_id": "20261202T080000Z-000002", "modo": "rebuild"})
    )
    assert error.estado == "error" and error.error == "PERSISTENCE_INCOMPLETE"

    def roto() -> list[IdentidadFila]:
        raise RuntimeError("caída")

    pg.identidades = roto  # type: ignore[method-assign]
    fallo = servicio.lanzar(estado.model_copy(update={"run_id": "20261202T080000Z-000003"}))
    assert fallo.error == "INTERNAL_ERROR"

    with pytest.raises(PersistenceRunNotFoundError):
        servicio.estado("20261202T080000Z-ffffff")
    with pytest.raises(PersistenceRunNotFoundError):
        servicio.estado("../../etc/passwd")


def test_cli(servicio: ServicioPersistencia, pg: FilasFalsas, capsys: Any) -> None:
    assert cli.main(["--verify"], servicio) == 1  # queda el huérfano de Garrick
    assert '"modo": "verify"' in capsys.readouterr().out
    garrick = next(
        r["id"]
        for r in json.loads(FIXTURE.read_text(encoding="utf-8"))["data"]
        if r["attributes"].get("slug") == "garrick-ollivander"
    )
    pg.filas.append(fila("garrick-ollivander", casa=None, potterdb_id=garrick))
    assert cli.main(["--reconcile"], servicio) == 0
    pg.filas = []
    assert cli.main(["--rebuild"], servicio) == 2
    with pytest.raises(SystemExit):
        cli.main([], servicio)
