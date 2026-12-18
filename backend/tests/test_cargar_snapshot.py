"""Pruebas de verificación, carga y compensación de copias ANR1."""

import sys
from pathlib import Path
from types import SimpleNamespace
from unittest.mock import MagicMock

import pytest

from app.cli import cargar_snapshot as cli
from app.core.config import Settings
from app.core.errors import BinaryCorruptedError, ValidationFailedError
from app.repositories.anr1 import EscritorAnr1, TipoEntrada
from app.services import cargar_snapshot as carga
from app.services.snapshots import TABLAS

SID = "20261127T080000Z-abcdef"
CSV = b"id\n1\n"
XML = (
    b'<personaje slug="harry" actualizado-en="2026-01-01T00:00:00Z">'
    b"<nombre>Harry</nombre></personaje>"
)


def _copia(
    ruta: Path, *, tablas: tuple[str, ...] = TABLAS, medio: str = "media/harry/retrato.jpg"
) -> Path:
    with EscritorAnr1(ruta, incluye_medios=True) as escritor:
        for tabla in tablas:
            escritor.agregar(f"csv/{tabla}.csv", TipoEntrada.CSV, [CSV])
        escritor.agregar(medio, TipoEntrada.MEDIO, [b"foto"])
        escritor.agregar("xml/gryffindor/harry.xml", TipoEntrada.XML, [XML])
        escritor.cerrar({"snapshot_id": SID, "tablas": [f"csv/{t}.csv" for t in tablas]})
    return ruta


@pytest.fixture
def destino(tmp_path: Path, monkeypatch: pytest.MonkeyPatch) -> SimpleNamespace:
    """Prepara dobles del cursor SQL y BaseX para observar sus efectos."""
    settings = Settings(data_dir=tmp_path / "data", database_url="postgresql://localhost/test")
    settings.data_dir.mkdir()
    conexion = MagicMock()
    cursor = conexion.__enter__.return_value.cursor.return_value.__enter__.return_value
    cursor.fetchone.side_effect = [(False,), (2,), (2,)]
    cursor.copy.return_value.__enter__.return_value.__iter__.return_value = [CSV]
    basex = MagicMock()
    basex.documentos.return_value = []
    conectar = MagicMock(return_value=conexion)
    monkeypatch.setattr(carga.psycopg, "connect", conectar)
    monkeypatch.setattr(carga, "crear_repositorio_basex", lambda _: basex)
    return SimpleNamespace(
        settings=settings, conexion=conexion, cursor=cursor, basex=basex, conectar=conectar
    )


def test_dry_run_y_fichero_alterado(tmp_path: Path, destino: SimpleNamespace) -> None:
    """Verificar por defecto y rechazar un byte alterado sin abrir conexiones."""
    ruta = _copia(tmp_path / "copia.anr")
    resumen = carga.cargar_snapshot(destino.settings, ruta)
    assert resumen.snapshot_id == SID
    assert resumen.por_tipo == {"csv": 4, "medio": 1, "xml": 1}
    bytes_copia = ruta.read_bytes()
    ruta.write_bytes(bytes_copia.replace(b"foto", b"fOto", 1))
    with pytest.raises(BinaryCorruptedError, match="retrato.jpg"):
        carga.cargar_snapshot(destino.settings, ruta, aplicar=True)
    destino.conectar.assert_not_called()


@pytest.mark.parametrize(
    ("opciones", "error"),
    [
        ({"tablas": ("casa", "usuario", "personaje", "medio")}, "orden de carga"),
        ({"tablas": tuple(reversed(TABLAS))}, "orden de carga"),
        ({"medio": "media/harry/publicar.exe"}, "medio inválida"),
    ],
)
def test_rutas_y_tablas_permitidas(
    opciones: dict[str, object], error: str, tmp_path: Path, destino: SimpleNamespace
) -> None:
    """Una copia válida a nivel de CRC tampoco puede elegir tablas ni destinos arbitrarios."""
    ruta = _copia(tmp_path / "copia.anr", **opciones)
    with pytest.raises(BinaryCorruptedError, match=error):
        carga.cargar_snapshot(destino.settings, ruta, aplicar=True)
    destino.conectar.assert_not_called()


@pytest.mark.parametrize("ocupada", ["sql", "xml", "medios"])
def test_destino_ocupado(ocupada: str, tmp_path: Path, destino: SimpleNamespace) -> None:
    """Comprueba cada capa antes de borrar las casas precargadas."""
    if ocupada == "sql":
        destino.cursor.fetchone.side_effect = [(True,)]
    elif ocupada == "xml":
        destino.basex.documentos.return_value = [("a.xml", "<a/>")]
    else:
        destino.settings.media_dir.mkdir()
        (destino.settings.media_dir / "exists").touch()
    with pytest.raises(ValidationFailedError, match="anuario vacío"):
        carga.cargar_snapshot(destino.settings, _copia(tmp_path / "copia.anr"), aplicar=True)
    assert destino.cursor.execute.call_count == 2


def test_carga_y_limpieza_si_falla_commit(tmp_path: Path, destino: SimpleNamespace) -> None:
    """Repite la carga tras un fallo de confirmación, sin restos de medios ni XML."""
    ruta = _copia(tmp_path / "copia.anr")
    destino.conexion.__exit__.side_effect = RuntimeError("commit")
    with pytest.raises(RuntimeError, match="commit"):
        carga.cargar_snapshot(destino.settings, ruta, aplicar=True)
    assert not destino.settings.media_dir.exists()
    assert destino.basex.consultar.call_args.args[1] == {"ruta": "gryffindor/harry.xml"}
    destino.conexion.__exit__.side_effect = None
    destino.cursor.fetchone.side_effect = [(False,), (2,), (2,)]
    carga.cargar_snapshot(destino.settings, ruta, aplicar=True)
    assert (destino.settings.media_dir / "harry" / "retrato.jpg").read_bytes() == b"foto"
    assert destino.cursor.copy.call_count == 16
    assert destino.basex.guardar.call_args.args[0] == "gryffindor/harry.xml"


@pytest.mark.parametrize("nombre", ["retrato.jpg", "video.mp4", "video-poster.jpg"])
def test_recupera_todos_los_medios_publicados(
    nombre: str, tmp_path: Path, destino: SimpleNamespace
) -> None:
    """La API publica tres ficheros por personaje y la copia los recupera todos."""
    ruta = _copia(tmp_path / "copia.anr", medio=f"media/harry/{nombre}")
    carga.cargar_snapshot(destino.settings, ruta, aplicar=True)
    assert (destino.settings.media_dir / "harry" / nombre).read_bytes() == b"foto"


def test_rechaza_fila_distinta_despues_de_copy(tmp_path: Path, destino: SimpleNamespace) -> None:
    """La comprobación de filas ocurre dentro de la transacción y antes de escribir XML."""
    destino.cursor.copy.return_value.__enter__.return_value.__iter__.return_value = [b"id\n2\n"]
    with pytest.raises(BinaryCorruptedError, match="difieren"):
        carga.cargar_snapshot(destino.settings, _copia(tmp_path / "copia.anr"), aplicar=True)
    destino.basex.guardar.assert_not_called()
    assert destino.conexion.__exit__.call_args.args[0] is BinaryCorruptedError


def test_cli_id_fichero_y_error(
    tmp_path: Path,
    destino: SimpleNamespace,
    monkeypatch: pytest.MonkeyPatch,
    capsys: pytest.CaptureFixture,
) -> None:
    """El punto de entrada acepta ambos orígenes y devuelve 1 al fallar."""
    settings = destino.settings
    monkeypatch.setattr(cli, "get_settings", lambda: settings)
    settings.anr1_dir.mkdir()
    ruta = _copia(settings.anr1_dir / f"{SID}.anr")
    monkeypatch.setattr(sys, "argv", ["cargar_snapshot", SID])
    assert cli.main() == 0
    assert SID in capsys.readouterr().out
    monkeypatch.setattr(sys, "argv", ["cargar_snapshot", str(ruta), "--aplicar"])
    assert cli.main() == 0
    ruta.unlink()
    assert cli.main() == 1
    assert "FileNotFoundError" in capsys.readouterr().err
