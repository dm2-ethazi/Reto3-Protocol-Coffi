"""Capa binaria: retratos, vídeo, subidas por trozos y Range (contrato §4.7)."""

from __future__ import annotations

import subprocess
from pathlib import Path
from typing import Any

import pytest
from fastapi.testclient import TestClient

from app.api.deps import get_conexion, get_media_service
from app.core.config import Settings
from app.core.errors import (
    CharacterNotFoundError,
    LocationOutOfRangeError,
    MediaNotFoundError,
    MediaTooLargeError,
    MediaTypeUnsupportedError,
    ValidationFailedError,
    VideoTooLongError,
    VideoUnreadableError,
)
from app.models.media import NuevaSubida
from app.models.personaje import Ubicacion
from app.services.media import ServicioMedios


class ConexionFalsa:
    """Conexión de la petición: la confirmación se comprueba, no se abre PostgreSQL."""

    def __init__(self) -> None:
        self.commits = 0

    def commit(self) -> None:
        self.commits += 1

    def close(self) -> None:
        return None

    def rollback(self) -> None:
        return None


class RepoFalso:
    """Doble mínimo del repositorio: guarda lo que la capa binaria le manda."""

    def __init__(self) -> None:
        self.personajes = {"harry-potter": object()}
        self.medios_guardados: list[dict[str, Any]] = []
        self.referencias: list[dict[str, Any]] = []
        self.ubicaciones: list[Ubicacion] = []
        self.borrados: list[tuple[str, str]] = []
        self.filas: dict[tuple[str, str], dict[str, Any]] = {}

    def detalle(self, slug: str) -> object:
        if slug not in self.personajes:
            raise CharacterNotFoundError(f"No hay personaje con slug «{slug}»")
        return self.personajes[slug]

    def guardar_medio(self, **datos: Any) -> None:
        self.medios_guardados.append(datos)
        self.filas[(datos["slug"], datos["tipo"])] = {
            **datos,
            "estado": "publicado",
            "actualizado_en": "2026-12-02T00:00:00Z",
        }

    def actualizar_referencias(self, slug: str, **datos: Any) -> bool:
        self.referencias.append({"slug": slug, **datos})
        return True

    def medio(self, slug: str, tipo: str) -> dict[str, Any] | None:
        return self.filas.get((slug, tipo))

    def medios(self, slug: str) -> list[dict[str, Any]]:
        self.detalle(slug)
        return [fila for (otro, _), fila in self.filas.items() if otro == slug]

    def todos_medios(self) -> list[dict[str, Any]]:
        return list(self.filas.values())

    def borrar_medio(self, slug: str, tipo: str) -> dict[str, Any] | None:
        self.borrados.append((slug, tipo))
        return self.filas.pop((slug, tipo), None)

    def limpiar_referencias(self, slug: str, tipo: str) -> None:
        self.borrados.append((slug, f"ref-{tipo}"))

    def actualizar_ubicacion(self, slug: str, ubicacion: Ubicacion) -> object:
        self.detalle(slug)
        self.ubicaciones.append(ubicacion)
        return object()


def _ejecutar_falso(contenido: bytes = b"salida") -> Any:
    def ejecutar(orden: list[str]) -> subprocess.CompletedProcess[bytes]:
        Path(orden[-1]).write_bytes(contenido)
        return subprocess.CompletedProcess(orden, 0, b"", b"")

    return ejecutar


def _sonda(**cambios: Any) -> dict[str, Any]:
    base = {
        "codec": "mjpeg",
        "ancho": 800,
        "alto": 600,
        "duracion": 0.0,
        "video": True,
        "bitrate": 0,
    }
    base.update(cambios)
    return base


@pytest.fixture
def settings(tmp_path: Path) -> Settings:
    return Settings(
        data_dir=tmp_path / "data",
        log_dir=tmp_path / "logs",
        environment="test",
        app_version="test",
        api_tokens={"desktop": "test-token"},
        api_scopes={"desktop": ["read", "write", "admin"]},
        _env_file=None,
    )


def _servicio(
    settings: Settings,
    repo: RepoFalso,
    *,
    sondas: list[dict[str, Any]] | None = None,
    ejecutar: Any = None,
) -> ServicioMedios:
    pendientes = list(sondas or [_sonda()])

    def sondear(_ruta: Path) -> dict[str, Any]:
        return pendientes.pop(0) if len(pendientes) > 1 else pendientes[0]

    return ServicioMedios(
        settings,
        repo,  # type: ignore[arg-type]
        ejecutar=ejecutar or _ejecutar_falso(),
        sondear=sondear,
    )


def test_retrato_publica_jpeg_reescalado(settings: Settings) -> None:
    repo = RepoFalso()
    servicio = _servicio(
        settings,
        repo,
        sondas=[_sonda(ancho=3000, alto=2000), _sonda(ancho=2048, alto=1365)],
    )

    resultado = servicio.guardar_retrato("harry-potter", b"\xff\xd8imagen", origen="camara")

    destino = settings.media_dir / "harry-potter" / "retrato.jpg"
    assert destino.is_file()
    assert resultado.ancho == 2048
    assert resultado.alto == 1365
    assert len(resultado.sha256) == 64
    assert repo.medios_guardados[0]["tipo"] == "retrato"
    assert repo.medios_guardados[0]["origen"] == "camara"
    assert repo.referencias[0]["retrato_ref"] == "media/harry-potter/retrato.jpg"
    assert not list((settings.media_dir / "harry-potter").glob(".entrada-*"))


def test_retrato_rechaza_lo_que_no_es_imagen(settings: Settings) -> None:
    servicio = _servicio(settings, RepoFalso(), sondas=[_sonda(codec="h264")])

    with pytest.raises(MediaTypeUnsupportedError):
        servicio.guardar_retrato("harry-potter", b"datos")


def test_retrato_acepta_el_webp_de_potterdb(settings: Settings) -> None:
    repo = RepoFalso()
    servicio = _servicio(settings, repo, sondas=[_sonda(codec="webp")])

    servicio.guardar_retrato("harry-potter", b"RIFFwebp")

    assert repo.medios_guardados[0]["codec"] == "jpeg"
    assert repo.medios_guardados[0]["mime"] == "image/jpeg"


def test_retrato_demasiado_grande(settings: Settings) -> None:
    ajustes = settings.model_copy(update={"media_max_retrato_bytes": 4})
    servicio = _servicio(ajustes, RepoFalso())

    with pytest.raises(MediaTooLargeError):
        servicio.guardar_retrato("harry-potter", b"12345")


def test_retrato_vacio_y_personaje_inexistente(settings: Settings) -> None:
    servicio = _servicio(settings, RepoFalso())

    with pytest.raises(MediaTypeUnsupportedError):
        servicio.guardar_retrato("harry-potter", b"")
    with pytest.raises(CharacterNotFoundError):
        servicio.guardar_retrato("nadie", b"x")


def test_video_transcodifica_y_publica_poster(settings: Settings) -> None:
    repo = RepoFalso()
    origen = settings.data_dir / "subida.mp4"
    origen.parent.mkdir(parents=True)
    origen.write_bytes(b"mp4" * 100)
    servicio = _servicio(
        settings,
        repo,
        sondas=[
            _sonda(codec="h264", ancho=1920, alto=1080, duracion=29.5),
            _sonda(codec="h264", ancho=1920, alto=1080, duracion=30.0, bitrate=4_000_000),
        ],
    )

    resultado = servicio.guardar_video("harry-potter", origen, origen="galeria")

    carpeta = settings.media_dir / "harry-potter"
    assert (carpeta / "video.mp4").is_file()
    assert (carpeta / "video-poster.jpg").is_file()
    assert resultado.duracion_s == 30
    fila = repo.medios_guardados[0]
    assert fila["tipo"] == "video"
    assert fila["poster"] == "media/harry-potter/video-poster.jpg"
    assert fila["codec"] == "h264/aac"
    assert repo.referencias[0]["video_duracion_s"] == 30


def test_video_de_mas_de_sesenta_segundos(settings: Settings) -> None:
    origen = settings.data_dir / "largo.mp4"
    origen.parent.mkdir(parents=True)
    origen.write_bytes(b"x")
    servicio = _servicio(settings, RepoFalso(), sondas=[_sonda(duracion=75.0)])

    with pytest.raises(VideoTooLongError):
        servicio.guardar_video("harry-potter", origen)


def test_video_ilegible_y_sin_pista(settings: Settings) -> None:
    origen = settings.data_dir / "raro.mp4"
    origen.parent.mkdir(parents=True)
    origen.write_bytes(b"x")
    sin_pista = _servicio(settings, RepoFalso(), sondas=[_sonda(video=False, duracion=0)])

    with pytest.raises(VideoUnreadableError):
        sin_pista.guardar_video("harry-potter", origen)
    with pytest.raises(VideoUnreadableError):
        sin_pista.guardar_video("harry-potter", settings.data_dir / "no-existe.mp4")


def test_video_final_demasiado_grande(settings: Settings) -> None:
    ajustes = settings.model_copy(update={"media_max_video_final_bytes": 1})
    origen = settings.data_dir / "video.mp4"
    origen.parent.mkdir(parents=True)
    origen.write_bytes(b"x")
    servicio = _servicio(ajustes, RepoFalso(), sondas=[_sonda(duracion=10.0)])

    with pytest.raises(MediaTooLargeError):
        servicio.guardar_video("harry-potter", origen)


def test_transcodificacion_fallida(settings: Settings) -> None:
    origen = settings.data_dir / "video.mp4"
    origen.parent.mkdir(parents=True)
    origen.write_bytes(b"x")

    def falla(orden: list[str]) -> subprocess.CompletedProcess[bytes]:
        return subprocess.CompletedProcess(orden, 1, b"", b"error")

    servicio = _servicio(settings, RepoFalso(), ejecutar=falla, sondas=[_sonda(duracion=5.0)])

    with pytest.raises(VideoUnreadableError):
        servicio.guardar_video("harry-potter", origen)


def test_ubicacion_valida_y_fuera_de_rango(settings: Settings) -> None:
    repo = RepoFalso()
    servicio = _servicio(settings, repo)
    lugar = Ubicacion(latitud=40.4168, longitud=-3.7038, nombre_lugar="Madrid")

    assert servicio.actualizar_ubicacion("harry-potter", lugar) == lugar
    assert repo.ubicaciones == [lugar]
    # El modelo ya no deja construir una ubicación inválida desde JSON; el servicio
    # conserva su comprobación para quien lo llame por dentro (model_construct).
    with pytest.raises(LocationOutOfRangeError):
        servicio.actualizar_ubicacion(
            "harry-potter",
            Ubicacion.model_construct(latitud=120, longitud=0, nombre_lugar="X"),
        )
    with pytest.raises(ValidationFailedError):
        servicio.actualizar_ubicacion(
            "harry-potter",
            Ubicacion.model_construct(latitud=0, longitud=0, nombre_lugar="  "),
        )


def test_subida_por_trozos_y_cierre(settings: Settings) -> None:
    repo = RepoFalso()
    servicio = _servicio(
        settings,
        repo,
        sondas=[_sonda(), _sonda(ancho=640, alto=480)],
        ejecutar=_ejecutar_falso(b"jpeg"),
    )

    sesion = servicio.abrir_sesion(NuevaSubida(slug="harry-potter", tipo="retrato", bytes_total=8))
    primero = servicio.recibir_trozo(sesion.subida_id, 0, b"1234")
    segundo = servicio.recibir_trozo(sesion.subida_id, 4, b"5678")

    assert primero.recibido == 4 and not primero.completo
    assert segundo.completo
    assert servicio.estado_sesion(sesion.subida_id).recibido == 8
    servicio.cerrar_sesion(sesion.subida_id, "harry-potter")
    assert not (settings.uploads_dir / sesion.subida_id).exists()


def test_subida_rechaza_huecos_y_otro_personaje(settings: Settings) -> None:
    servicio = _servicio(settings, RepoFalso())
    sesion = servicio.abrir_sesion(NuevaSubida(slug="harry-potter", tipo="video"))

    with pytest.raises(ValidationFailedError):
        servicio.recibir_trozo(sesion.subida_id, 10, b"x")
    with pytest.raises(MediaNotFoundError):
        servicio.recibir_trozo("0000000000000000", 0, b"x")
    with pytest.raises(ValidationFailedError):
        servicio.cerrar_sesion(sesion.subida_id, "otro")
    servicio.descartar_sesion(sesion.subida_id)
    assert not (settings.uploads_dir / sesion.subida_id).exists()


def test_fichero_confina_a_media_y_borra(settings: Settings) -> None:
    repo = RepoFalso()
    servicio = _servicio(settings, repo)
    carpeta = settings.media_dir / "harry-potter"
    carpeta.mkdir(parents=True)
    (carpeta / "retrato.jpg").write_bytes(b"jpeg")
    repo.filas[("harry-potter", "retrato")] = {
        "slug": "harry-potter",
        "tipo": "retrato",
        "ruta": "media/harry-potter/retrato.jpg",
        "poster": None,
        "mime": "image/jpeg",
        "sha256": "a" * 64,
    }

    ruta, mime, sha256 = servicio.fichero("harry-potter", "retrato")
    assert ruta == (carpeta / "retrato.jpg").resolve()
    assert mime == "image/jpeg"
    assert sha256 == "a" * 64

    repo.filas[("harry-potter", "video")] = {
        "slug": "harry-potter",
        "tipo": "video",
        "ruta": "../fuera.mp4",
        "poster": None,
        "mime": "video/mp4",
        "sha256": None,
    }
    with pytest.raises(MediaNotFoundError):
        servicio.fichero("harry-potter", "video")

    servicio.borrar("harry-potter", "retrato")
    assert not (carpeta / "retrato.jpg").exists()
    with pytest.raises(MediaNotFoundError):
        servicio.borrar("harry-potter", "retrato")


def test_rutas_de_medios_con_rango_y_etag(settings: Settings, app: Any) -> None:
    repo = RepoFalso()
    servicio = _servicio(settings, repo)
    carpeta = settings.media_dir / "harry-potter"
    carpeta.mkdir(parents=True)
    (carpeta / "video.mp4").write_bytes(b"0123456789")
    repo.filas[("harry-potter", "video")] = {
        "slug": "harry-potter",
        "tipo": "video",
        "ruta": "media/harry-potter/video.mp4",
        "poster": None,
        "mime": "video/mp4",
        "sha256": "b" * 64,
    }
    conexion = ConexionFalsa()
    app.dependency_overrides[get_media_service] = lambda: servicio
    app.dependency_overrides[get_conexion] = lambda: conexion
    cabeceras = {"Authorization": "Bearer test-token"}

    with TestClient(app) as cliente:
        completo = cliente.get("/api/v1/characters/harry-potter/media/video", headers=cabeceras)
        assert completo.status_code == 200
        assert completo.content == b"0123456789"
        assert completo.headers["etag"] == '"' + "b" * 64 + '"'
        assert completo.headers["accept-ranges"] == "bytes"

        tramo = cliente.get(
            "/api/v1/characters/harry-potter/media/video",
            headers={**cabeceras, "Range": "bytes=2-5"},
        )
        assert tramo.status_code == 206
        assert tramo.content == b"2345"
        assert tramo.headers["content-range"] == "bytes 2-5/10"

        sufijo = cliente.get(
            "/api/v1/characters/harry-potter/media/video",
            headers={**cabeceras, "Range": "bytes=-3"},
        )
        assert sufijo.content == b"789"

        cache = cliente.get(
            "/api/v1/characters/harry-potter/media/video",
            headers={**cabeceras, "If-None-Match": '"' + "b" * 64 + '"'},
        )
        assert cache.status_code == 304

        fuera = cliente.get(
            "/api/v1/characters/harry-potter/media/video",
            headers={**cabeceras, "Range": "bytes=99-"},
        )
        assert fuera.status_code == 416

        inexistente = cliente.get(
            "/api/v1/characters/harry-potter/media/retrato", headers=cabeceras
        )
        assert inexistente.status_code == 404
        assert inexistente.json()["code"] == "MEDIA_NOT_FOUND"


def test_rutas_de_subida_y_retrato(settings: Settings, app: Any) -> None:
    repo = RepoFalso()
    servicio = _servicio(
        settings,
        repo,
        sondas=[_sonda(), _sonda(ancho=800, alto=600)],
        ejecutar=_ejecutar_falso(b"jpeg"),
    )
    conexion = ConexionFalsa()
    app.dependency_overrides[get_media_service] = lambda: servicio
    app.dependency_overrides[get_conexion] = lambda: conexion
    cabeceras = {"Authorization": "Bearer test-token"}

    with TestClient(app) as cliente:
        retrato = cliente.put(
            "/api/v1/characters/harry-potter/portrait",
            content=b"\xff\xd8jpeg",
            headers={**cabeceras, "Content-Type": "image/jpeg"},
            params={"origen": "camara"},
        )
        assert retrato.status_code == 200
        assert retrato.json()["ancho"] == 800

        sesion = cliente.post(
            "/api/v1/uploads",
            json={"slug": "harry-potter", "tipo": "video", "bytes_total": 4},
            headers=cabeceras,
        )
        assert sesion.status_code == 201
        subida_id = sesion.json()["subida_id"]
        assert sesion.json()["chunk_size"] == 5 * 1024 * 1024

        trozo = cliente.put(
            f"/api/v1/uploads/{subida_id}",
            content=b"data",
            headers={**cabeceras, "Content-Type": "application/octet-stream"},
        )
        assert trozo.status_code == 200
        assert trozo.json()["completo"] is True

        assert (
            cliente.get(f"/api/v1/uploads/{subida_id}", headers=cabeceras).json()["recibido"] == 4
        )
        assert cliente.delete(f"/api/v1/uploads/{subida_id}", headers=cabeceras).status_code == 204

    assert conexion.commits >= 1


def test_borrar_medio_por_http(settings: Settings, app: Any) -> None:
    repo = RepoFalso()
    servicio = _servicio(settings, repo)
    carpeta = settings.media_dir / "harry-potter"
    carpeta.mkdir(parents=True)
    (carpeta / "retrato.jpg").write_bytes(b"jpeg")
    repo.filas[("harry-potter", "retrato")] = {
        "slug": "harry-potter",
        "tipo": "retrato",
        "ruta": "media/harry-potter/retrato.jpg",
        "poster": None,
        "mime": "image/jpeg",
        "sha256": "c" * 64,
    }
    app.dependency_overrides[get_media_service] = lambda: servicio
    app.dependency_overrides[get_conexion] = lambda: ConexionFalsa()
    cabeceras = {"Authorization": "Bearer test-token"}

    with TestClient(app) as cliente:
        respuesta = cliente.delete(
            "/api/v1/characters/harry-potter/media/retrato", headers=cabeceras
        )
        assert respuesta.status_code == 204
        assert not (carpeta / "retrato.jpg").exists()

        otra_vez = cliente.delete(
            "/api/v1/characters/harry-potter/media/retrato", headers=cabeceras
        )
        assert otra_vez.status_code == 404
        assert otra_vez.json()["code"] == "MEDIA_NOT_FOUND"
