"""ServicioAnr1: exportar, verificar, restaurar y traza (contrato §4.5)."""

import threading
from collections.abc import Iterator
from contextlib import contextmanager
from pathlib import Path

import pytest

from app.core.config import Settings
from app.core.errors import BinaryCorruptedError, SnapshotInProgressError, SnapshotNotFoundError
from app.repositories.anr1 import LectorAnr1, TipoEntrada
from app.services.snapshots import (
    EntradaFuente,
    FuenteMedios,
    FuentePostgres,
    ServicioAnr1,
    crear_servicio_anr1,
    nuevo_id,
)

CSV_PERSONAJE = b"id,slug,nombre\n1,harry-potter,Harry Potter\n2,luna-lovegood,\\N\n"


def enlace(destino: Path, origen: Path) -> None:
    """Crea un enlace simbólico o salta la prueba si el sistema no lo permite."""
    try:
        destino.symlink_to(origen)
    except OSError:  # WinError 1314: Windows exige modo desarrollador o administrador
        pytest.skip("el sistema no permite crear enlaces simbólicos")


class CopiaFalsa:
    def __init__(self) -> None:
        self.sentencias: list[str] = []

    @contextmanager
    def copiar(self, sentencia: str) -> Iterator[Iterator[bytes]]:
        self.sentencias.append(sentencia)
        tabla = sentencia.split()[1]
        datos = CSV_PERSONAJE if tabla == "personaje" else f"tabla,{tabla}\n".encode()
        yield iter([datos[:10], datos[10:]])


class FuenteXmlFalsa:
    nombre = "basex"
    es_medio = False

    def entradas(self) -> Iterator[EntradaFuente]:
        doc = b"<personaje slug='harry-potter'><resena>Hola</resena></personaje>"
        yield EntradaFuente("xml/gryffindor/harry-potter.xml", TipoEntrada.XML, lambda: iter([doc]))


@pytest.fixture
def medios(tmp_path: Path) -> Path:
    raiz = tmp_path / "data" / "media"
    (raiz / "harry-potter").mkdir(parents=True)
    (raiz / "harry-potter" / "retrato.jpg").write_bytes(b"\xff\xd8JPEG" * 100)
    (raiz / "harry-potter" / "video.mp4").write_bytes(b"\x00\x00\x00\x18ftypmp42" * 1000)
    (raiz / "harry-potter" / ".subida.tmp").write_bytes(b"a medias")
    (raiz / ".ocultos").mkdir()
    (raiz / ".ocultos" / "x.jpg").write_bytes(b"x")
    enlace(raiz / "enlace.jpg", raiz / "harry-potter" / "retrato.jpg")
    return raiz


@pytest.fixture
def servicio(tmp_path: Path, medios: Path) -> ServicioAnr1:
    return ServicioAnr1(
        tmp_path / "data" / "anr1",
        tmp_path / "data" / "restored",
        [FuentePostgres(CopiaFalsa()), FuenteXmlFalsa(), FuenteMedios(medios)],
        version_app="test",
    )


def test_exportar_completo(servicio: ServicioAnr1) -> None:
    sid = nuevo_id()
    resumen = servicio.exportar(sid)

    assert resumen.incluye_medios is True
    assert resumen.por_tipo == {"csv": 4, "xml": 1, "medio": 2}
    assert resumen.entradas == 8  # + manifiesto
    with LectorAnr1(servicio.existente(sid)) as lector:
        rutas = [e.ruta for e in lector.entradas]
        assert rutas == sorted(rutas)
        assert "media/harry-potter/.subida.tmp" not in rutas
        assert "media/enlace.jpg" not in rutas
        personaje = lector.entrada("csv/personaje.csv")
        assert personaje is not None
        assert lector.leer(personaje) == CSV_PERSONAJE
        manifiesto = lector.manifiesto()
    assert manifiesto["tablas"] == [
        "csv/casa.csv",
        "csv/importacion.csv",
        "csv/personaje.csv",
        "csv/medio.csv",
    ]
    assert manifiesto["fuentes"] == ["postgresql", "basex", "medios"]
    assert manifiesto["version_app"] == "test"


def test_exportar_sin_medios(servicio: ServicioAnr1) -> None:
    sid = nuevo_id()
    resumen = servicio.exportar(sid, incluir_medios=False)
    assert resumen.incluye_medios is False
    assert "medio" not in resumen.por_tipo
    assert servicio.verificar(sid).sha256_conjunto == resumen.sha256_conjunto


def test_copy_usa_csv_con_cabecera_y_null_n() -> None:
    copia = CopiaFalsa()
    list(FuentePostgres(copia, ["casa"]).entradas())[0].bloques().__next__()
    assert copia.sentencias == [
        "COPY casa TO STDOUT WITH (FORMAT csv, HEADER true, NULL '\\N', ENCODING 'UTF8')"
    ]


def test_tablas_fuera_de_la_lista_cerrada() -> None:
    with pytest.raises(ValueError, match="no permitidas"):
        FuentePostgres(CopiaFalsa(), ["personaje; DROP TABLE casa"])


def test_medios_sin_directorio(tmp_path: Path) -> None:
    assert list(FuenteMedios(tmp_path / "no-existe").entradas()) == []


def test_verificar_detecta_un_byte_alterado(servicio: ServicioAnr1) -> None:
    sid = nuevo_id()
    servicio.exportar(sid)
    ruta = servicio.existente(sid)
    with LectorAnr1(ruta) as lector:
        entrada = lector.entrada("media/harry-potter/video.mp4")
    assert entrada is not None
    datos = bytearray(ruta.read_bytes())
    datos[entrada.offset + 100] ^= 0x01
    ruta.write_bytes(bytes(datos))

    with pytest.raises(BinaryCorruptedError, match="video.mp4"):
        servicio.verificar(sid)


def test_restaurar_extrae_todo_en_restored(servicio: ServicioAnr1, medios: Path) -> None:
    sid = nuevo_id()
    servicio.exportar(sid)

    resumen = servicio.restaurar(sid)

    destino = servicio._restaurados / sid
    assert resumen.directorio == f"restored/{sid}"
    assert resumen.entradas == 8
    assert "csv/personaje.csv" in resumen.tablas
    assert (destino / "csv" / "personaje.csv").read_bytes() == CSV_PERSONAJE
    assert (destino / "media" / "harry-potter" / "video.mp4").read_bytes() == (
        medios / "harry-potter" / "video.mp4"
    ).read_bytes()
    assert (destino / "manifest.json").is_file()

    # Restaurar otra vez sustituye el directorio sin dejar temporales.
    servicio.restaurar(sid)
    assert sorted(p.name for p in servicio._restaurados.iterdir()) == [sid]


def test_restaurar_corrupto_no_escribe_nada(servicio: ServicioAnr1) -> None:
    sid = nuevo_id()
    servicio.exportar(sid)
    ruta = servicio.existente(sid)
    datos = bytearray(ruta.read_bytes())
    datos[40] ^= 0x01
    ruta.write_bytes(bytes(datos))

    with pytest.raises(BinaryCorruptedError):
        servicio.restaurar(sid)
    assert not (servicio._restaurados / sid).exists()


def test_restaurar_fallo_a_medias_limpia_el_temporal(
    servicio: ServicioAnr1, monkeypatch: pytest.MonkeyPatch
) -> None:
    sid = nuevo_id()
    servicio.exportar(sid)

    def falla(*_args: object) -> None:
        raise OSError("disco lleno")

    monkeypatch.setattr(servicio, "_extraer", falla)
    with pytest.raises(OSError):
        servicio.restaurar(sid)
    assert list(servicio._restaurados.iterdir()) == []


def test_restaurar_rechaza_destino_enlazado(tmp_path: Path, servicio: ServicioAnr1) -> None:
    sid = nuevo_id()
    servicio.exportar(sid)
    real = tmp_path / "otro"
    real.mkdir()
    servicio._restaurados.parent.mkdir(parents=True, exist_ok=True)
    enlace(servicio._restaurados, real)
    with pytest.raises(BinaryCorruptedError, match="enlace"):
        servicio.restaurar(sid)


def test_extraer_confina_la_ruta(tmp_path: Path, servicio: ServicioAnr1) -> None:
    sid = nuevo_id()
    servicio.exportar(sid)
    raiz = tmp_path / "raiz"
    raiz.mkdir()
    enlace(raiz / "csv", tmp_path)
    with LectorAnr1(servicio.existente(sid)) as lector:
        entrada = lector.entrada("csv/casa.csv")
        assert entrada is not None
        with pytest.raises(BinaryCorruptedError, match="fuera del destino"):
            servicio._extraer(lector, entrada, raiz)
        (raiz / "csv").unlink()
        (raiz / "xml").mkdir()
        enlace(raiz / "xml" / "gryffindor", raiz / "xml")
        xml = lector.entrada("xml/gryffindor/harry-potter.xml")
        assert xml is not None
        with pytest.raises(BinaryCorruptedError, match="Enlace"):
            servicio._extraer(lector, xml, raiz)


def test_ids_y_snapshots_inexistentes(servicio: ServicioAnr1) -> None:
    with pytest.raises(SnapshotNotFoundError, match="no válido"):
        servicio.ruta("../../etc/passwd")
    with pytest.raises(SnapshotNotFoundError, match="No existe"):
        servicio.existente("20261127T080000Z-abcdef")
    with pytest.raises(SnapshotNotFoundError):
        servicio.estado("20261127T080000Z-abcdef")


def test_un_solo_escritor(servicio: ServicioAnr1) -> None:
    with servicio._cerrojo.tomar():
        assert servicio.ocupado() is True
        with pytest.raises(SnapshotInProgressError):
            servicio.exportar(nuevo_id())
    assert servicio.ocupado() is False


def test_cerrojo_entre_procesos(servicio: ServicioAnr1) -> None:
    """Otro proceso con el fichero bloqueado: el segundo escritor recibe 409."""

    import fcntl

    ruta = servicio._dir / ".lock"
    ruta.parent.mkdir(parents=True, exist_ok=True)
    listo = threading.Event()
    soltar = threading.Event()

    def otro() -> None:
        with ruta.open("a+b") as fichero:
            fcntl.flock(fichero.fileno(), fcntl.LOCK_EX)
            listo.set()
            soltar.wait(5)

    hilo = threading.Thread(target=otro)
    hilo.start()
    listo.wait(5)
    try:
        with pytest.raises(SnapshotInProgressError):
            servicio.exportar(nuevo_id())
    finally:
        soltar.set()
        hilo.join()


def test_traza_en_el_ultimo_snapshot(servicio: ServicioAnr1) -> None:
    assert servicio.traza("harry-potter").presente is False

    servicio.exportar("20261127T080000Z-000001", incluir_medios=False)
    traza = servicio.traza("harry-potter")
    assert traza.presente is True
    assert traza.checksum is not None and traza.checksum.startswith("sha256:")

    servicio.exportar("20261127T090000Z-000002")
    assert servicio.ultimo() == servicio.ruta("20261127T090000Z-000002")
    con_medios = servicio.traza("harry-potter")
    assert con_medios.tamano is not None and traza.tamano is not None
    assert con_medios.tamano > traza.tamano
    assert servicio.traza("luna-lovegood").presente is False


def test_traza_solo_con_medios_y_snapshot_corrupto(tmp_path: Path, medios: Path) -> None:
    servicio = ServicioAnr1(tmp_path / "anr1", tmp_path / "rest", [FuenteMedios(medios)])
    sid = "20261127T080000Z-000001"
    servicio.exportar(sid)
    traza = servicio.traza("harry-potter")
    assert traza.presente is True and traza.checksum is not None

    servicio.ruta(sid).write_bytes(b"basura")
    assert servicio.traza("harry-potter").presente is False


def test_ultimo_sin_directorio(tmp_path: Path) -> None:
    assert ServicioAnr1(tmp_path / "nada", tmp_path / "r", []).ultimo() is None


def test_crear_servicio_segun_configuracion(tmp_path: Path) -> None:
    sin_bd = crear_servicio_anr1(Settings(data_dir=tmp_path))
    assert [f.nombre for f in sin_bd._fuentes] == ["medios"]
    con_bd = crear_servicio_anr1(
        Settings(data_dir=tmp_path, database_url="postgresql://u@localhost/x")
    )
    assert [f.nombre for f in con_bd._fuentes] == ["postgresql", "medios"]
    assert con_bd._dir == tmp_path / "anr1"
