"""Pruebas del comando de consola `app.cli.usuarios` contra una base simulada."""

from datetime import UTC, datetime
from typing import Any

import pytest

from app.cli import usuarios
from app.core.config import Settings
from app.models.auth import UsuarioPublico

AHORA = datetime(2026, 12, 15, 12, 0, tzinfo=UTC)


class CursorListar:
    """Cursor que devuelve la lista de cuentas para `ServicioUsuarios.listar`."""

    def __init__(self, filas: list[dict[str, Any]]) -> None:
        self.filas = filas
        self.cerrado = False

    def execute(self, consulta: str, parametros: object = None) -> None:
        return None

    def fetchall(self) -> list[dict[str, Any]]:
        return self.filas

    def close(self) -> None:
        self.cerrado = True


class ConexionFalsa:
    """Conexión mínima con un cursor de lista y contadores de transacción."""

    def __init__(self, filas: list[dict[str, Any]]) -> None:
        self.filas = filas
        self.commits = 0
        self.rollbacks = 0
        self.cerrada = False

    def cursor(self) -> CursorListar:
        return CursorListar(self.filas)

    def commit(self) -> None:
        self.commits += 1

    def rollback(self) -> None:
        self.rollbacks += 1

    def close(self) -> None:
        self.cerrada = True


class ServicioFalso:
    """Sustituye al servicio real para probar el alta sin base de datos."""

    creados: list[Any] = []

    def __init__(self, conexion: Any) -> None:
        self.conexion = conexion

    def listar(self) -> list[Any]:
        return []

    def crear(self, datos: Any) -> UsuarioPublico:
        ServicioFalso.creados.append(datos)
        return UsuarioPublico(
            usuario=datos.usuario,
            rol=datos.rol,
            activo=True,
            creado_en=AHORA,
            actualizado_en=AHORA,
        )


@pytest.fixture
def con_db(monkeypatch: pytest.MonkeyPatch) -> ConexionFalsa:
    conexion = ConexionFalsa(
        [
            {
                "usuario": "admin",
                "rol": "admin",
                "activo": True,
                "creado_en": AHORA,
                "actualizado_en": AHORA,
            }
        ]
    )
    monkeypatch.setattr(
        usuarios, "get_settings", lambda: Settings(database_url="postgresql://x@localhost/x")
    )
    monkeypatch.setattr(usuarios, "conectar", lambda _url: conexion)
    return conexion


def test_sin_base_datos_devuelve_2(
    monkeypatch: pytest.MonkeyPatch, capsys: pytest.CaptureFixture[str]
) -> None:
    monkeypatch.setattr(usuarios, "get_settings", lambda: Settings(database_url=None))
    assert usuarios.main(["--listar"]) == 2
    assert "DATABASE_URL" in capsys.readouterr().out


def test_listar_muestra_usuario_rol_y_estado(
    con_db: ConexionFalsa, capsys: pytest.CaptureFixture[str]
) -> None:
    assert usuarios.main(["--listar"]) == 0
    assert "admin\tadmin\tactivo" in capsys.readouterr().out
    assert con_db.cerrada


def test_crear_con_password_corta_no_crea(
    monkeypatch: pytest.MonkeyPatch, con_db: ConexionFalsa, capsys: pytest.CaptureFixture[str]
) -> None:
    monkeypatch.setattr("getpass.getpass", lambda _: "corta")
    assert usuarios.main(["--crear", "jairo"]) == 1
    assert "al menos 8" in capsys.readouterr().out


def test_crear_por_consola_con_password_repetida(
    con_db: ConexionFalsa,
    monkeypatch: pytest.MonkeyPatch,
    capsys: pytest.CaptureFixture[str],
) -> None:
    respuestas = iter(["secreto1", "secreto1"])
    monkeypatch.setattr("getpass.getpass", lambda _texto: next(respuestas))
    ServicioFalso.creados = []
    monkeypatch.setattr(usuarios, "ServicioUsuarios", ServicioFalso)
    assert usuarios.main(["--crear", "jairo", "--rol", "basico"]) == 0
    salida = capsys.readouterr().out
    assert "Usuario creado: jairo (basico)" in salida
    assert "Token" not in salida and "secreto1" not in salida
    assert con_db.commits == 1


def test_crear_por_consola_con_password_distinta(
    con_db: ConexionFalsa,
    monkeypatch: pytest.MonkeyPatch,
    capsys: pytest.CaptureFixture[str],
) -> None:
    respuestas = iter(["secreto1", "secreto2"])
    monkeypatch.setattr("getpass.getpass", lambda _texto: next(respuestas))
    assert usuarios.main(["--crear", "jairo"]) == 1
    assert "no coinciden" in capsys.readouterr().out


def test_error_del_servicio_hace_rollback(
    con_db: ConexionFalsa,
    monkeypatch: pytest.MonkeyPatch,
    capsys: pytest.CaptureFixture[str],
) -> None:
    class ServicioRoto(ServicioFalso):
        def crear(self, datos: Any) -> UsuarioPublico:
            raise RuntimeError("duplicado")

    monkeypatch.setattr(usuarios, "ServicioUsuarios", ServicioRoto)
    monkeypatch.setattr("getpass.getpass", lambda _: "secreto1")
    assert usuarios.main(["--crear", "jairo"]) == 1
    assert "No se pudo completar" in capsys.readouterr().out
    assert con_db.rollbacks == 1


def test_cambio_sin_eco(con_db, monkeypatch, capsys):
    """El cambio solicita confirmación y no muestra el valor."""
    import secrets
    from unittest.mock import Mock

    clave = secrets.token_urlsafe()
    pedir = Mock(return_value=clave)
    servicio = Mock()
    monkeypatch.setattr("getpass.getpass", pedir)
    monkeypatch.setattr(usuarios, "ServicioUsuarios", lambda _: servicio)
    assert usuarios.main(["--cambiar", "admin"]) == 0
    assert con_db.commits == 1 and pedir.call_count == 2
    assert servicio.actualizar.call_args.args[1].password.get_secret_value() == clave
    assert clave not in capsys.readouterr().out
