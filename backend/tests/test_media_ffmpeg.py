"""Fotos y vídeos con FFmpeg de verdad: los dobles no ven qué formatos acepta."""

from __future__ import annotations

import shutil
import subprocess
from pathlib import Path

import pytest

from app.core.config import Settings
from app.services.media import ServicioMedios
from tests.test_media import RepoFalso

pytestmark = pytest.mark.skipif(
    not (shutil.which("ffmpeg") and shutil.which("ffprobe")), reason="Instala FFmpeg"
)


@pytest.fixture
def servicio(tmp_path: Path) -> ServicioMedios:
    """Servicio con las herramientas reales y un almacén temporal."""

    return ServicioMedios(Settings(_env_file=None, data_dir=tmp_path), RepoFalso())  # type: ignore[arg-type,call-arg]


def _generar(destino: Path, *opciones: str, medida: str) -> Path:
    """Crea un fichero de muestra con FFmpeg."""

    orden = ["ffmpeg", "-nostdin", "-v", "error", "-f", "lavfi", "-i", f"testsrc=size={medida}"]
    subprocess.run([*orden, *opciones, str(destino)], check=True, timeout=120)
    return destino


@pytest.mark.parametrize("extension", ["jpg", "png", "webp"])
@pytest.mark.parametrize(
    ("medida", "final"), [("640x480", (640, 480)), ("4000x3000", (2048, 1536))]
)
def test_retrato_real(
    servicio: ServicioMedios, tmp_path: Path, extension: str, medida: str, final: tuple[int, int]
) -> None:
    """Cada formato admitido se publica como JPEG, también las fotos grandes de un móvil."""

    origen = _generar(tmp_path / f"foto.{extension}", "-frames:v", "1", medida=medida)
    resultado = servicio.guardar_retrato("harry-potter", origen.read_bytes())

    assert (resultado.ancho, resultado.alto) == final
    publicado = tmp_path / "media/harry-potter/retrato.jpg"
    assert publicado.read_bytes().startswith(b"\xff\xd8")
    assert [p.name for p in publicado.parent.iterdir()] == ["retrato.jpg"]


def test_video_real(servicio: ServicioMedios, tmp_path: Path) -> None:
    """Un MP4 corto se convierte y genera su póster."""

    origen = _generar(tmp_path / "datos.bin", "-t", "2", "-f", "mp4", medida="640x480")
    servicio.guardar_video("harry-potter", origen)

    carpeta = tmp_path / "media/harry-potter"
    assert (carpeta / "video.mp4").stat().st_size > 0
    assert any(p.suffix == ".jpg" for p in carpeta.iterdir())
