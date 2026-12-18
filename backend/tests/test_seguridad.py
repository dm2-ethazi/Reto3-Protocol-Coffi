"""Regresiones de seguridad en los límites de la API y sus almacenes."""

import hashlib
import json
import secrets
import shutil
import subprocess
import sys
import xml.etree.ElementTree as ET
from datetime import UTC, datetime
from unittest.mock import Mock

import pytest
from pydantic import ValidationError

from app.api.deps import get_conexion, get_media_service
from app.core.config import Settings
from app.core.errors import (
    MediaNotFoundError,
    MediaTooLargeError,
    ValidationFailedError,
    XmlValidationFailedError,
)
from app.core.rutas import confinada
from app.core.security import Scope, hash_password, scope_requerido, scopes_de
from app.models.auth import UsuarioCambio
from app.models.personaje import PersonajeNuevo, PersonajePatch
from app.repositories.basex import RepositorioBaseX, cuerpo_consulta
from app.repositories.postgres import RepositorioPostgres
from app.repositories.usuarios import RepositorioUsuarios
from app.repositories.xml_documento import desde_xml
from app.services import media, usuarios
from app.services.csv import ServicioCsv, _json
from app.services.xml import _lista_de_variable
from tests import test_usuarios as cuentas
from tests.test_csv import RepositorioFalso, exportado, personaje
from tests.test_media import RepoFalso, _servicio, _sonda

UNITY = {"Authorization": "Bearer test-unity"}


@pytest.mark.parametrize("ruta", ["/docs", "/redoc", "/openapi.json"])
def test_docs(client, settings, ruta):
    """El relevo recibe 404 incluso si solo aporta un indicador."""
    assert client.get(ruta).status_code == 200
    for nombre in ("Forwarded", "X-Forwarded-Host", "X-Forwarded-For", "X-Forwarded-Proto"):
        assert client.get(ruta, headers={nombre: "https"}).status_code == 404
    settings.api_docs_publicas = True
    assert client.get(ruta, headers={"X-Forwarded-Host": "localhost"}).status_code == 200


def test_permisos(client, settings):
    """Unity no puede administrar ni ver capas. Todas las copias son privadas."""
    assert scopes_de(settings, "otro") == {Scope.READ}
    settings.api_scopes["unity"] = ["admin", "read", "write"]
    for metodo, ruta in [
        ("GET", "auth/users"),
        ("DELETE", "auth/users/admin/sessions"),
        ("POST", "auth/logout"),
        ("GET", "exports/csv/characters"),
        ("POST", "snapshots"),
    ]:
        assert client.request(metodo, "/api/v1/" + ruta, headers=UNITY).status_code == 403
    for ruta in ("snapshots", "snapshots/x", "snapshots/x/file"):
        assert scope_requerido("GET", "/api/v1/" + ruta) == Scope.ADMIN


def test_login_independiente(client, settings, monkeypatch):
    """Se entrega un secreto nuevo, solo se persiste el hash y se respeta recordar."""
    from app.api.v1.routes import auth

    servicio, repo = cuentas._servicio()
    clave = secrets.token_urlsafe()
    repo.datos["admin"]["password_hash"] = hash_password(clave, iterations=1000)
    settings.database_url = "simulada"
    monkeypatch.setattr(auth, "conectar", lambda _: Mock())
    monkeypatch.setattr(auth, "ServicioUsuarios", lambda _: servicio)
    anteriores = set()
    for recordar, horas in [(False, 12), (True, 720)]:
        r = client.post(
            "/api/v1/auth/token", json={"usuario": "admin", "password": clave, "recordar": recordar}
        )
        assert r.status_code == 200 and r.headers["cache-control"] == "no-store"
        datos = r.json()
        assert datos["token"] not in anteriores
        anteriores.add(datos["token"])
        assert hashlib.sha256(datos["token"].encode()).hexdigest() == repo.datos["admin"]["huella"]
        assert (
            datetime.fromisoformat(datos["caduca_en"]) - cuentas.AHORA
        ).total_seconds() == horas * 3600
        assert (
            datos["rol"] == "admin" and datos["cliente"] == "admin" and "admin" in datos["scopes"]
        )


def test_senuelo(monkeypatch):
    """Cada rechazo hace una comprobación PBKDF2."""
    servicio, repo = cuentas._servicio()
    verificar = Mock(wraps=usuarios.verificar_password)
    monkeypatch.setattr(usuarios, "verificar_password", verificar)
    assert servicio.iniciar_sesion("nadie", "no") is None
    assert verificar.call_args.args[1].startswith("pbkdf2_sha256$600000$")
    assert servicio.iniciar_sesion("ADMIN", "admln") is None
    assert verificar.call_count == 2 and "huella" not in repo.datos["admin"]


def test_inicial_sin_clave(monkeypatch, caplog):
    """No se crea una cuenta con una contraseña conocida."""
    with pytest.raises(ValidationError):
        Settings(admin_inicial_password="corta")
    repo = Mock()
    repo.contar.return_value = 0
    monkeypatch.setattr(usuarios, "RepositorioUsuarios", lambda _: repo)
    monkeypatch.setattr(usuarios, "conectar", lambda _: Mock())
    assert not usuarios.asegurar_admin_inicial(Settings(database_url="simulada"))
    repo.crear.assert_not_called()
    assert "ADMIN_INICIAL_PASSWORD" in caplog.text


def test_sql_solo_parametros():
    """Orden, búsqueda, filtros y slug no aportan sintaxis SQL."""
    entrada = "xyz' ; --"
    conexion = Mock()
    cursor = conexion.cursor.return_value
    cursor.fetchone.return_value = {"canonico": "xyz"}
    cursor.fetchall.return_value = []
    repo = RepositorioPostgres(conexion)
    repo.listar(casa=entrada, rol=entrada, q=entrada, orden=entrada)
    repo.medio(entrada, "video")
    assert len(cursor.execute.call_args_list) >= 3
    for llamada in cursor.execute.call_args_list:
        consulta, parametros = llamada.args
        assert entrada not in consulta and entrada in str(parametros)
    with pytest.raises(ValueError):
        RepositorioUsuarios(conexion).actualizar("x", {entrada: True})


def test_asignacion():
    """Ni altas ni parches pueden escribir columnas internas."""
    for modelo, datos in [
        (UsuarioCambio, {"activo": True, "protegido": True}),
        (PersonajePatch, {"nombre": "A", "row_hash": "x"}),
        (PersonajeNuevo, {"slug": "../x", "nombre": "A"}),
    ]:
        with pytest.raises(ValidationError):
            modelo.model_validate(datos)


def test_xquery():
    """Q1 a Q6 envían cada valor en un nodo separado de la consulta."""
    repo = RepositorioBaseX(Mock(), "xsd")
    repo.asegurar_base = Mock()
    repo.consultar = Mock(side_effect=["[]", "[]", "[]", "", "", "0"])
    valor = """O'Brien </text><variable name="v"/> & $x"""
    repo.q1_casa(valor)
    repo.q2_buscar(valor)
    repo.q3_recuento()
    repo.q4_modificar("x", "familia", valor, marcar=True, ahora=datetime.now(UTC))
    repo.q5_validar(valor)
    repo.borrar(valor)
    for i, llamada in enumerate(repo.consultar.call_args_list):
        consulta, *variables = llamada.args
        raiz = ET.fromstring(cuerpo_consulta(consulta, variables[0] if variables else {}))
        assert valor not in consulta and raiz[0].text == consulta
        assert (valor in [v.get("value") for v in raiz[1:]]) == (i != 2)


@pytest.mark.parametrize("entidad", ['SYSTEM "file:///inexistente"', '"x"', '"&b;&b;"'])
def test_sin_entidades(entidad):
    """Las DTD se rechazan antes del parser y antes de enviar a BaseX."""
    xml = f'<!DOCTYPE personaje [<!ENTITY b "ab"><!ENTITY a {entidad}>]><personaje>&a;</personaje>'
    cliente = Mock()
    with pytest.raises(XmlValidationFailedError):
        desde_xml(xml)
    with pytest.raises(XmlValidationFailedError):
        RepositorioBaseX(cliente, "xsd").validar(xml)
    cliente.post.assert_not_called()


@pytest.mark.parametrize("texto", ["=1", "+1", "-1", "@x", "'=1", "  +1", "''x", r"\N"])
def test_csv(texto):
    """El prefijo de seguridad se deshace exactamente una vez."""
    bruto, filas = exportado(personaje(nombre_original=texto))
    assert filas[1][filas[0].index("nombre_original")] == "'" + texto
    fila = ServicioCsv(RepositorioFalso()).leer(bruto.encode())[0]
    assert fila.nombre_original == texto


def test_medios(settings, tmp_path):
    """Ni rutas absolutas ni enlaces permiten salir de la carpeta de la ficha."""
    repo = RepoFalso()
    servicio = _servicio(settings, repo, sondas=[_sonda(ancho=50000, alto=50000)])
    with pytest.raises(MediaTooLargeError):
        servicio.guardar_retrato("harry-potter", b"x")
    for ruta in ("media/../privado", str(tmp_path.resolve()), "media/otro/x"):
        repo.filas["harry-potter", "video"] = {"ruta": ruta}
        with pytest.raises(MediaNotFoundError):
            servicio.fichero("harry-potter", "video")
    with pytest.raises(ValidationFailedError):
        servicio._carpeta_sesion("../x")
    assert confinada(settings.media_dir, "a/../b") is None
    assert confinada(settings.media_dir, "C:/a") is None


def test_enlaces(settings):
    """También se rechaza una carpeta enlazada a otra dentro de la raíz."""
    settings.media_dir.mkdir(parents=True, exist_ok=True)
    servicio = _servicio(settings, RepoFalso())
    enlace = settings.media_dir / "enlace"
    destino = settings.media_dir / "otra"
    destino.mkdir()
    if sys.platform == "win32":
        # Una unión de directorios no requiere el privilegio de crear enlaces simbólicos.
        import _winapi

        _winapi.CreateJunction(str(destino), str(enlace))
    else:
        enlace.symlink_to(destino, target_is_directory=True)
    assert confinada(settings.media_dir, "enlace/x") is None
    with pytest.raises(ValidationFailedError):
        servicio._carpeta_personaje("enlace")


def test_ffmpeg(monkeypatch, tmp_path, settings):
    """Comandos sin shell, rutas absolutas y lista cerrada de formatos y protocolos."""
    monkeypatch.chdir(tmp_path)
    ruta = media.Path("-i")
    ruta.write_bytes(b"#EXTM3U\n#EXTINF:1,\nfile:///inexistente\n")
    if shutil.which("ffprobe"):
        with pytest.raises(media._HerramientaError):
            media._sondear("ffprobe", ruta)
    ejecutar = Mock(return_value=subprocess.CompletedProcess([], 1, b"", b""))
    monkeypatch.setattr(subprocess, "run", ejecutar)
    with pytest.raises(media._HerramientaError):
        media._sondear("ffprobe", ruta)
    with pytest.raises(media.VideoUnreadableError):
        media.ServicioMedios(settings, Mock())._transcodificar(ruta, tmp_path / "salida.mp4")
    for llamada in ejecutar.call_args_list:
        orden = llamada.args[0]
        assert str(ruta.absolute()) in orden and not llamada.kwargs.get("shell")
        assert orden[orden.index("-protocol_whitelist") + 1] == "file"
        assert not {"concat", "hls", "dash", "image2"} & set(
            orden[orden.index("-format_whitelist") + 1].split(",")
        )


def test_cabeceras_y_fuerza_bruta(client, settings):
    """Cambiar cabeceras no da nuevos intentos ni inyecta líneas de log."""
    assert client.get("/health", headers={"X-Forwarded-Host": "a/b"}).status_code == 400
    for i in range(11):
        r = client.post(
            "/api/v1/auth/token",
            headers={
                "X-Forwarded-For": f"192.0.2.{i}",
                "Authorization": f"Bearer {i}",
                "X-Request-ID": "x\r\ny",
            },
            json={"usuario": "x", "password": "x"},
        )
        assert r.status_code == (401 if i < 10 else 429)
        assert "\n" not in r.headers["X-Request-ID"]
    client.get("/linea%0Aotra%E2%80%A8x")
    for linea in (settings.log_dir / "api.log").read_text("utf8").splitlines():
        assert isinstance(json.loads(linea), dict)


def test_limites(client):
    """Comprueba tamaño por trozos y profundidad antes de decodificar JSON."""
    ruta = "/api/v1/auth/token"
    assert client.post(ruta, content=iter([b"A" * 600000] * 2)).status_code == 413
    assert (
        client.post(
            ruta, content=b"[" * 5000 + b"]" * 5000, headers={"content-type": "application/json"}
        ).status_code
        == 400
    )


@pytest.mark.parametrize("lat,lon", [(91, 0), (-91, 0), (0, 181), (0, -181)])
def test_t17(app, client, auth_headers, lat, lon):
    """Los dos ejes devuelven el código de ubicación del contrato."""
    app.dependency_overrides[get_conexion] = lambda: Mock()
    app.dependency_overrides[get_media_service] = lambda: Mock()
    r = client.put(
        "/api/v1/characters/harry-potter/location",
        headers=auth_headers,
        json={"latitud": lat, "longitud": lon, "nombre_lugar": "X"},
    )
    assert r.status_code == 400 and r.json()["code"] == "LOCATION_OUT_OF_RANGE"


def test_avisa_de_clave_retirada(monkeypatch, caplog):
    """Indica cómo recuperar el acceso sin revelar la clave antigua."""
    repo = Mock()
    repo.contar.return_value = 1
    repo.hash_de.return_value = hash_password("admln", iterations=1000)
    monkeypatch.setattr(usuarios, "RepositorioUsuarios", lambda _: repo)
    monkeypatch.setattr(usuarios, "conectar", lambda _: Mock())
    assert not usuarios.asegurar_admin_inicial(Settings(database_url="simulada"))
    assert "--cambiar admin" in caplog.text and "admln" not in caplog.text
    repo.crear.assert_not_called()


def test_json_en_campos():
    """El JSON dentro del texto de CSV y Q4 tiene el mismo límite."""
    profundo = "[" * 80 + "]" * 80
    with pytest.raises(ValidationFailedError):
        _json(profundo, "alias")
    with pytest.raises(ValidationFailedError):
        _lista_de_variable(profundo)


def test_unity_descarga_medio(app, client, settings):
    """El token integrado puede recibir los bytes de un medio publicado."""
    repo = RepoFalso()
    ruta = "media/harry-potter/video.mp4"
    fichero = settings.data_dir / ruta
    fichero.parent.mkdir(parents=True)
    fichero.write_bytes(b"contenido")
    repo.filas["harry-potter", "video"] = {"ruta": ruta, "mime": "video/mp4", "sha256": "a" * 64}
    app.dependency_overrides[get_media_service] = lambda: _servicio(settings, repo)
    r = client.get("/api/v1/characters/harry-potter/media/video", headers=UNITY)
    assert r.status_code == 200 and r.content == b"contenido"
