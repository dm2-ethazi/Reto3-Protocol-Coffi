"""Pruebas del comando `app.cli.purga` con PostgreSQL, BaseX y medios simulados."""

import json
from pathlib import Path
from types import SimpleNamespace
from typing import Any

import pytest

from app.cli import purga
from app.core.limpieza import ROLES
from app.models.documento import FichaNarrativa


class CursorFalso:
    """Cursor que devuelve filas en el SELECT inicial y acepta UPDATE/DELETE."""

    def __init__(self, conexion: "ConexionFalsa") -> None:
        self.conexion = conexion
        self.consultas: list[tuple[str, Any]] = []

    def execute(self, consulta: str, parametros: Any = None) -> None:
        self.consultas.append((consulta, parametros))
        self.conexion.ejecutadas.append((consulta, parametros))
        if self.conexion.falla_en is not None and self.conexion.falla_en in consulta:
            raise RuntimeError("fallo simulado")

    def fetchall(self) -> list[dict[str, Any]]:
        return list(self.conexion.filas)

    def close(self) -> None:
        return None


class ConexionFalsa:
    """Conexión mínima para leer filas y contar commits y rollbacks."""

    def __init__(self, filas: list[dict[str, Any]], falla_en: str | None = None) -> None:
        self.filas = filas
        self.falla_en = falla_en
        self.ejecutadas: list[tuple[str, Any]] = []
        self.commits = 0
        self.rollbacks = 0
        self.cerrada = False

    def cursor(self) -> CursorFalso:
        return CursorFalso(self)

    def commit(self) -> None:
        self.commits += 1

    def rollback(self) -> None:
        self.rollbacks += 1

    def close(self) -> None:
        self.cerrada = True


class XmlFalso:
    """Registra cargas y borrados sin hablar con BaseX."""

    def __init__(self) -> None:
        self.cargadas: list[str] = []
        self.borradas: list[str] = []

    def cargar_narrativa(self, ficha: FichaNarrativa, ahora: Any = None) -> Any:
        self.cargadas.append(ficha.slug)
        return SimpleNamespace(accion="actualizacion")

    def borrar(self, slug: str) -> int:
        self.borradas.append(slug)
        return 1


def _fila(
    slug: str, potterdb_id: str | None, rol: str | None, casa: str | None = "Gryffindor"
) -> dict[str, Any]:
    return {
        "slug": slug,
        "potterdb_id": potterdb_id,
        "rol": rol,
        "casa": casa,
        "retrato_ref": f"media/{slug}/retrato.jpg",
        "video_ref": None,
    }


def _evidencia(
    _fuente: Path,
) -> tuple[dict[str, FichaNarrativa], dict[str, str | None], dict[str, str | None]]:
    narrativa = FichaNarrativa(
        slug="harry-potter",
        casa="Gryffindor",
        potterdb_id="p1",
        nombre="Harry Potter",
    )
    return {"p1": narrativa}, {"p1": "Acebo, pluma de fénix, 27,9 cm"}, {"p1": "alumnado"}


def test_evidencia_recorre_paginas_y_descarta_resto(tmp_path: Path) -> None:
    (tmp_path / "indice.json").write_text("{}", encoding="utf-8")
    (tmp_path / "roto.json").write_text("{no es json", encoding="utf-8")
    datos = json.loads(
        Path(__file__).parent.joinpath("fixtures", "potterdb_pagina.json").read_text(
            encoding="utf-8"
        )
    )
    (tmp_path / "pagina-1.json").write_text(json.dumps(datos), encoding="utf-8")

    narrativas, varitas, roles = purga.evidencia(tmp_path)

    assert "9e3f7ce4-b9a7-4244-b709-dae5c1f1d4a8" in narrativas
    assert varitas["9e3f7ce4-b9a7-4244-b709-dae5c1f1d4a8"]
    assert roles["9e3f7ce4-b9a7-4244-b709-dae5c1f1d4a8"] in ROLES


def test_borrar_ficheros_respeta_media_dir(tmp_path: Path) -> None:
    media = tmp_path / "media"
    carpeta = media / "harry-potter"
    carpeta.mkdir(parents=True)
    (carpeta / "retrato.jpg").write_bytes(b"jpg")
    (carpeta / "video.mp4").write_bytes(b"mp4")
    fuera = tmp_path / "secreto.txt"
    fuera.write_text("no se toca", encoding="utf-8")

    borrados = purga._borrar_ficheros(
        media, "harry-potter", ["media/harry-potter/retrato.jpg", "../secreto.txt", None]
    )

    assert borrados == 2
    assert not carpeta.exists()
    assert fuera.exists()


def test_ejecutar_simula_sin_escribir(
    tmp_path: Path, monkeypatch: pytest.MonkeyPatch
) -> None:
    conexion = ConexionFalsa(
        [_fila("harry-potter", "p1", "alumnado"), _fila("resto", "p2", "resto")]
    )
    settings = SimpleNamespace(
        database_url="postgresql://x", potterdb_dir=tmp_path, media_dir=tmp_path / "media"
    )
    monkeypatch.setattr(purga, "get_settings", lambda: settings)
    monkeypatch.setattr(purga, "evidencia", _evidencia)
    monkeypatch.setattr(purga, "crear_repositorio_basex", lambda _s: object())
    monkeypatch.setattr(purga, "ServicioXml", lambda _repo: XmlFalso())
    monkeypatch.setattr(purga, "conectar", lambda _url: conexion)

    resumen = purga.ejecutar(aplicar=False)

    assert resumen["vivas"] == 2 and resumen["purgadas"] == 1
    assert resumen["actualizadas"] == 0 and resumen["documentos_borrados"] == 0
    assert conexion.rollbacks == 1 and conexion.commits == 0
    assert conexion.cerrada


def test_ejecutar_aplica_actualiza_y_purga(
    tmp_path: Path, monkeypatch: pytest.MonkeyPatch
) -> None:
    media = tmp_path / "media"
    (media / "resto").mkdir(parents=True)
    (media / "resto" / "retrato.jpg").write_bytes(b"jpg")
    conexion = ConexionFalsa(
        [
            _fila("harry-potter", "p1", "alumnado"),
            _fila("resto", "p2", "resto"),
            _fila("sin-evidencia", "p9", "profesorado"),
        ]
    )
    xml = XmlFalso()
    settings = SimpleNamespace(
        database_url="postgresql://x", potterdb_dir=tmp_path, media_dir=media
    )
    monkeypatch.setattr(purga, "get_settings", lambda: settings)
    monkeypatch.setattr(purga, "evidencia", _evidencia)
    monkeypatch.setattr(purga, "crear_repositorio_basex", lambda _s: object())
    monkeypatch.setattr(purga, "ServicioXml", lambda _repo: xml)
    monkeypatch.setattr(purga, "conectar", lambda _url: conexion)

    resumen = purga.ejecutar(aplicar=True)

    assert resumen["actualizadas"] == 2 and resumen["purgadas"] == 1
    assert resumen["sin_evidencia"] == 1 and resumen["documentos_borrados"] == 1
    assert resumen["ficheros_borrados"] == 1 and resumen["errores"] == 0
    assert xml.cargadas == ["harry-potter"]
    assert xml.borradas == ["resto"]
    assert conexion.commits == 1
    actualizacion = next(p for c, p in conexion.ejecutadas if "UPDATE personaje" in c)
    assert actualizacion[0] == "alumnado" and actualizacion[2] == "harry-potter"


def test_ejecutar_cuenta_errores_sin_cortar(
    tmp_path: Path, monkeypatch: pytest.MonkeyPatch, capsys: pytest.CaptureFixture[str]
) -> None:
    conexion = ConexionFalsa([_fila("resto", "p2", "resto")], falla_en="DELETE FROM")
    settings = SimpleNamespace(
        database_url="postgresql://x", potterdb_dir=tmp_path, media_dir=tmp_path / "media"
    )
    monkeypatch.setattr(purga, "get_settings", lambda: settings)
    monkeypatch.setattr(purga, "evidencia", _evidencia)
    monkeypatch.setattr(purga, "crear_repositorio_basex", lambda _s: None)
    monkeypatch.setattr(purga, "conectar", lambda _url: conexion)

    resumen = purga.ejecutar(aplicar=True)

    assert resumen["errores"] == 1
    assert "error al purgar resto" in capsys.readouterr().err
    assert conexion.rollbacks == 1


def test_main_sin_configuracion_devuelve_2(
    monkeypatch: pytest.MonkeyPatch, capsys: pytest.CaptureFixture[str]
) -> None:
    monkeypatch.setattr(
        purga, "get_settings", lambda: SimpleNamespace(database_url=None, potterdb_dir=Path("x"))
    )
    assert purga.main([]) == 2
    assert "Falta DATABASE_URL" in capsys.readouterr().err


def test_main_imprime_informe(
    monkeypatch: pytest.MonkeyPatch, tmp_path: Path, capsys: pytest.CaptureFixture[str]
) -> None:
    monkeypatch.setattr(
        purga,
        "get_settings",
        lambda: SimpleNamespace(database_url="postgresql://x", potterdb_dir=tmp_path),
    )
    monkeypatch.setattr(purga, "ejecutar", lambda aplicar: {"aplicar": aplicar, "errores": 0})
    assert purga.main([]) == 0
    assert '"aplicar": false' in capsys.readouterr().out

    monkeypatch.setattr(purga, "ejecutar", lambda aplicar: {"aplicar": aplicar, "errores": 1})
    assert purga.main(["--aplicar"]) == 1
