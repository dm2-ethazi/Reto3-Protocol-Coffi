"""Capa binaria: retratos, vídeos y ubicación (contrato §4.7 y §6.1).

Los bytes viven en `data/media`; PostgreSQL solo guarda sus metadatos. Toda escritura
sigue el mismo camino: fichero temporal en la carpeta del personaje, sondeo con
ffprobe, transcodificación si hace falta, sha256 y publicación con `os.replace`; después
se actualiza la fila de `medio` y la referencia del personaje. El nombre del fichero lo
genera el servidor y ninguna ruta se compone con texto libre del cliente.

Las subidas grandes (vídeo de hasta 200 MB) no caben en el cuerpo de 100 MB de un Quick
Tunnel: `POST /uploads` abre una sesión y los trozos de 5 MB se añaden con
`PUT /uploads/{subida_id}?offset=`, de forma reanudable.
"""

from __future__ import annotations

import hashlib
import json
import logging
import os
import re
import secrets
import shutil
import subprocess
from collections.abc import Callable, Iterator
from pathlib import Path
from typing import Any, Final

from app.core.config import Settings
from app.core.errors import (
    LocationOutOfRangeError,
    MediaNotFoundError,
    MediaTooLargeError,
    MediaTypeUnsupportedError,
    ValidationFailedError,
    VideoTooLongError,
    VideoUnreadableError,
)
from app.core.rutas import confinada
from app.models.media import (
    EstadoSubida,
    Medio,
    NuevaSubida,
    ResultadoRetrato,
    ResultadoVideo,
    SesionSubida,
    TrozoSubido,
)
from app.models.personaje import SLUG_PATTERN, Ubicacion
from app.repositories.postgres import RepositorioPostgres

logger = logging.getLogger("anuario.media")

PATRON_SUBIDA: Final[re.Pattern[str]] = re.compile(r"^[0-9a-f]{16}$")
#: PotterDB sirve sus imágenes como WebP aunque la URL acabe en `.jpg`.
FORMATOS_RETRATO: Final[frozenset[str]] = frozenset({"mjpeg", "png", "webp"})
_CODEC_VIDEO: Final[str] = "h264/aac"


class _HerramientaError(Exception):
    """ffmpeg o ffprobe no han podido leer el fichero."""


_MAX_PIXELES: Final = 25_000_000
# Solo entradas autocontenidas. Quedan fuera HLS, DASH, concat e image2 (patrones).
_ENTRADA: Final = (
    "-protocol_whitelist",
    "file",
    "-format_whitelist",
    "mov,mp4,m4a,3gp,3g2,mj2,matroska,webm,avi,jpeg_pipe,png_pipe,webp_pipe",
    "-max_pixels",
    str(_MAX_PIXELES),
    "-max_alloc",
    "134217728",
)


def _dimensiones(info: dict[str, Any]) -> None:
    """Acota la superficie antes de decodificar o reescalar."""
    ancho, alto = info["ancho"], info["alto"]
    if min(ancho, alto) <= 0 or max(ancho, alto) > 16384 or ancho * alto > _MAX_PIXELES:
        raise MediaTooLargeError("Dimensiones de imagen o vídeo no admitidas")


def _ejecutar(orden: list[str]) -> subprocess.CompletedProcess[bytes]:
    """Ejecuta ffmpeg/ffprobe sin shell: la lista de argumentos nunca se interpreta."""

    try:
        return subprocess.run(orden, capture_output=True, check=False, timeout=600)
    except (OSError, subprocess.TimeoutExpired) as exc:
        raise _HerramientaError(type(exc).__name__) from exc


def _sondear(ffprobe: str, ruta: Path) -> dict[str, Any]:
    """ffprobe en JSON: códec, dimensiones, duración y bitrate reales."""

    resultado = _ejecutar(
        [
            ffprobe,
            "-v",
            "error",
            "-print_format",
            "json",
            "-show_entries",
            "stream=codec_type,codec_name,width,height,duration:format=duration,bit_rate",
            *_ENTRADA,
            # Por la extensión, FFmpeg elegiría image2, que admite patrones y está vetado.
            *(("-f", "jpeg_pipe") if ruta.suffix == ".jpg" else ()),
            str(ruta.absolute()),
        ]
    )
    if resultado.returncode != 0:
        raise _HerramientaError("ffprobe no pudo leer el fichero")
    try:
        datos = json.loads(resultado.stdout or b"{}")
    except ValueError as exc:
        raise _HerramientaError("ffprobe devolvió un JSON ilegible") from exc
    if not isinstance(datos, dict):
        raise _HerramientaError("ffprobe devolvió un JSON inesperado")
    crudo_pistas = datos.get("streams", [])
    pistas = (
        [p for p in crudo_pistas if isinstance(p, dict)] if isinstance(crudo_pistas, list) else []
    )
    video = next((p for p in pistas if p.get("codec_type") == "video"), None)
    crudo_formato = datos.get("format")
    formato: dict[str, Any] = crudo_formato if isinstance(crudo_formato, dict) else {}
    duracion = _numero(video.get("duration") if video else None) or _numero(formato.get("duration"))
    return {
        "codec": video.get("codec_name") if video else None,
        "ancho": int(video.get("width") or 0) if video else 0,
        "alto": int(video.get("height") or 0) if video else 0,
        "duracion": duracion or 0.0,
        "video": video is not None,
        "bitrate": int(_numero(formato.get("bit_rate")) or 0),
    }


def _numero(valor: Any) -> float | None:
    """Convierte a número; None si el valor no lo es."""
    try:
        return float(valor)
    except (TypeError, ValueError):
        return None


def _huella(ruta: Path) -> tuple[str, int]:
    """sha256 y tamaño del fichero publicado, en una sola lectura por bloques."""

    resumen = hashlib.sha256()
    tamano = 0
    with ruta.open("rb") as fichero:
        while bloque := fichero.read(1024 * 1024):
            resumen.update(bloque)
            tamano += len(bloque)
    return resumen.hexdigest(), tamano


def leer_trozo(ruta: Path, inicio: int, fin: int) -> Iterator[bytes]:
    """Genera el tramo [inicio, fin] para una respuesta Range sin cargar el fichero."""

    with ruta.open("rb") as fichero:
        fichero.seek(inicio)
        pendiente = fin - inicio + 1
        while pendiente > 0:
            bloque = fichero.read(min(1024 * 1024, pendiente))
            if not bloque:
                return
            pendiente -= len(bloque)
            yield bloque


class ServicioMedios:
    """Guarda medios, sirve sus bytes y mantiene la fila de `medio` sincronizada."""

    def __init__(
        self,
        settings: Settings,
        repositorio: RepositorioPostgres,
        *,
        ejecutar: Callable[[list[str]], subprocess.CompletedProcess[bytes]] | None = None,
        sondear: Callable[[Path], dict[str, Any]] | None = None,
    ) -> None:
        """Guarda la configuración, el repositorio y las funciones que procesan el vídeo."""
        self._settings = settings
        self._repo = repositorio
        self._ejecutar = ejecutar or _ejecutar
        self._sondear = sondear or (lambda ruta: _sondear(settings.ffprobe_bin, ruta))

    # -- escritura de medios -------------------------------------------------

    def guardar_retrato(
        self,
        slug: str,
        datos: bytes,
        *,
        origen: str | None = None,
    ) -> ResultadoRetrato:
        """Retrato JPEG/PNG de hasta 8 MB y 2048 px de lado, reescalado en servidor."""

        self._repo.detalle(slug)
        if not datos:
            raise MediaTypeUnsupportedError("El retrato está vacío")
        if len(datos) > self._settings.media_max_retrato_bytes:
            raise MediaTooLargeError("El retrato supera los 8 MB")

        carpeta = self._carpeta_personaje(slug)
        entrada = carpeta / f".entrada-{secrets.token_hex(6)}"
        salida = carpeta / f".retrato-{secrets.token_hex(6)}.jpg"
        try:
            entrada.write_bytes(datos)
            try:
                info = self._sondear(entrada)
            except _HerramientaError as exc:
                raise MediaTypeUnsupportedError(
                    "El retrato no es una imagen que se pueda leer"
                ) from exc
            if not info["video"] or info["codec"] not in FORMATOS_RETRATO:
                raise MediaTypeUnsupportedError("El retrato debe ser JPEG, PNG o WebP")
            _dimensiones(info)
            self._reescalar(entrada, salida, info)
            try:
                final = self._sondear(salida)
            except _HerramientaError as exc:
                raise MediaTypeUnsupportedError("No se pudo procesar el retrato") from exc
            ancho, alto = int(final["ancho"]), int(final["alto"])
            if ancho <= 0 or alto <= 0:
                raise MediaTypeUnsupportedError("El retrato no tiene dimensiones válidas")
            sha256, bytes_final = _huella(salida)
            ruta = f"media/{slug}/retrato.jpg"
            os.replace(salida, self._settings.data_dir / ruta)
        finally:
            entrada.unlink(missing_ok=True)
            salida.unlink(missing_ok=True)

        self._repo.guardar_medio(
            slug=slug,
            tipo="retrato",
            mime="image/jpeg",
            bytes_=bytes_final,
            sha256=sha256,
            ancho=ancho,
            alto=alto,
            duracion_s=None,
            origen=origen,
            ruta=ruta,
            poster=None,
            codec="jpeg",
            bitrate=None,
        )
        self._repo.actualizar_referencias(slug, retrato_ref=ruta)
        logger.info(
            "retrato_guardado",
            extra={"slug": slug, "bytes": bytes_final, "sha256": sha256[:12]},
        )
        return ResultadoRetrato(sha256=sha256, ancho=ancho, alto=alto)

    def guardar_video(
        self,
        slug: str,
        ruta_origen: Path,
        *,
        origen: str | None = None,
    ) -> ResultadoVideo:
        """Vídeo de hasta 60 s y 200 MB: H.264/AAC 1080p, póster, sha256 y Range."""

        self._repo.detalle(slug)
        if ruta_origen.is_symlink() or not ruta_origen.is_file():
            raise VideoUnreadableError("No hay ningún fichero que subir")
        if ruta_origen.stat().st_size > self._settings.media_max_video_origen_bytes:
            raise MediaTooLargeError("El vídeo original supera los 200 MB")
        try:
            info = self._sondear(ruta_origen)
        except _HerramientaError as exc:
            raise VideoUnreadableError("El fichero no es un vídeo legible") from exc
        if not info["video"] or info["duracion"] <= 0:
            raise VideoUnreadableError("El fichero no tiene pista de vídeo")
        _dimensiones(info)
        if info["duracion"] > self._settings.video_max_s + 0.5:
            raise VideoTooLongError(
                f"El vídeo dura {int(round(info['duracion']))} s; "
                f"el máximo es {self._settings.video_max_s} s"
            )

        carpeta = self._carpeta_personaje(slug)
        video_tmp = carpeta / f".video-{secrets.token_hex(6)}.mp4"
        poster_tmp = carpeta / f".poster-{secrets.token_hex(6)}.jpg"
        try:
            self._transcodificar(ruta_origen, video_tmp)
            if video_tmp.stat().st_size > self._settings.media_max_video_final_bytes:
                raise MediaTooLargeError("El vídeo final supera los 64 MB")
            self._generar_poster(video_tmp, poster_tmp, info["duracion"])
            try:
                final = self._sondear(video_tmp)
            except _HerramientaError:
                final = info
            duracion = max(1, min(self._settings.video_max_s, int(round(final["duracion"]))))
            sha256, bytes_final = _huella(video_tmp)
            ancho, alto = int(final["ancho"]), int(final["alto"])
            bitrate = int(final["bitrate"]) or None
            ruta_video = f"media/{slug}/video.mp4"
            ruta_poster = f"media/{slug}/video-poster.jpg"
            os.replace(poster_tmp, self._settings.data_dir / ruta_poster)
            os.replace(video_tmp, self._settings.data_dir / ruta_video)
        finally:
            video_tmp.unlink(missing_ok=True)
            poster_tmp.unlink(missing_ok=True)

        self._repo.guardar_medio(
            slug=slug,
            tipo="video",
            mime="video/mp4",
            bytes_=bytes_final,
            sha256=sha256,
            ancho=ancho or None,
            alto=alto or None,
            duracion_s=duracion,
            origen=origen,
            ruta=ruta_video,
            poster=ruta_poster,
            codec=_CODEC_VIDEO,
            bitrate=bitrate,
        )
        self._repo.actualizar_referencias(slug, video_ref=ruta_video, video_duracion_s=duracion)
        logger.info(
            "video_guardado",
            extra={"slug": slug, "duracion_s": duracion, "bytes": bytes_final},
        )
        return ResultadoVideo(duracion_s=duracion, sha256=sha256)

    def actualizar_ubicacion(self, slug: str, ubicacion: Ubicacion) -> Ubicacion:
        """Q4: el lugar muggle del personaje, con latitud y longitud en rango."""

        if not -90 <= ubicacion.latitud <= 90 or not -180 <= ubicacion.longitud <= 180:
            raise LocationOutOfRangeError("Latitud o longitud fuera de rango")
        if not ubicacion.nombre_lugar.strip():
            raise ValidationFailedError("El lugar no puede estar vacío")
        self._repo.actualizar_ubicacion(slug, ubicacion)
        return ubicacion

    # -- lectura -------------------------------------------------------------

    def fichero(self, slug: str, tipo: str) -> tuple[Path, str, str | None]:
        """Ruta confinada a data/media, MIME y sha256 de un medio publicado."""

        fila = self._repo.medio(slug, tipo)
        if fila is None or not fila.get("ruta"):
            raise MediaNotFoundError(f"El personaje «{slug}» no tiene {tipo}")
        ruta = self._ruta_publicada(str(fila["ruta"]), slug)
        if not ruta.is_file():
            raise MediaNotFoundError(f"El fichero de {tipo} no está publicado")
        mime = str(fila.get("mime") or "application/octet-stream")
        huella = fila.get("sha256")
        if not re.fullmatch(r"[a-zA-Z0-9.+-]+/[a-zA-Z0-9.+-]+", mime) or (
            huella and not re.fullmatch(r"[a-zA-Z0-9_-]+", huella)
        ):
            raise MediaNotFoundError("Metadatos de medio no válidos")
        return ruta, mime, huella

    def _ruta_publicada(self, valor: str, slug: str) -> Path:
        """Solo admite referencias relativas de la carpeta de la ficha, sin enlaces."""
        ruta = confinada(self._settings.media_dir, valor, con_prefijo=True)
        if ruta is None or ruta.parent.name != slug or len(valor.split("/")) != 3:
            raise MediaNotFoundError("Referencia de medio no válida")
        return ruta

    def medios(self, slug: str) -> list[Medio]:
        """Metadatos de los medios de un personaje vivo."""

        self._repo.detalle(slug)
        return [Medio.model_validate(fila) for fila in self._repo.medios(slug)]

    def todos(self) -> list[Medio]:
        """Todos los medios publicados, para /sources/binary."""

        return [Medio.model_validate(fila) for fila in self._repo.todos_medios()]

    def borrar(self, slug: str, tipo: str) -> None:
        """Retira la fila y sus ficheros sin salir de data/media."""

        self._repo.detalle(slug)
        fila = self._repo.borrar_medio(slug, tipo)
        if fila is None:
            raise MediaNotFoundError(f"El personaje «{slug}» no tiene {tipo}")
        for clave in ("ruta", "poster"):
            valor = fila.get(clave)
            if not valor:
                continue
            try:
                ruta = self._ruta_publicada(str(valor), slug)
            except MediaNotFoundError:
                continue
            ruta.unlink(missing_ok=True)
        self._repo.limpiar_referencias(slug, tipo)

    # -- subidas por trozos --------------------------------------------------

    def abrir_sesion(self, datos: NuevaSubida) -> SesionSubida:
        """POST /uploads: carpeta propia con metadatos y un `datos.bin` aún vacío."""

        self._repo.detalle(datos.slug)
        subida_id = secrets.token_hex(8)
        carpeta = self._ruta_subida(subida_id)
        carpeta.mkdir(parents=True, exist_ok=False)
        meta = {
            "slug": datos.slug,
            "tipo": datos.tipo,
            "origen": datos.origen,
            "bytes_total": datos.bytes_total,
        }
        (carpeta / "meta.json").write_text(json.dumps(meta), encoding="utf-8")
        (carpeta / "datos.bin").touch()
        logger.info(
            "subida_abierta",
            extra={"subida_id": subida_id, "slug": datos.slug, "tipo": datos.tipo},
        )
        return SesionSubida(subida_id=subida_id, chunk_size=self._settings.upload_chunk_bytes)

    def estado_sesion(self, subida_id: str) -> EstadoSubida:
        """GET /uploads/{id}: permite reanudar sin repetir los trozos ya recibidos."""

        carpeta = self._carpeta_sesion(subida_id)
        meta = self._meta(carpeta)
        recibido = (carpeta / "datos.bin").stat().st_size
        total = meta.get("bytes_total")
        return EstadoSubida(
            subida_id=subida_id,
            recibido=recibido,
            total=int(total) if isinstance(total, int) else None,
        )

    def recibir_trozo(self, subida_id: str, offset: int, datos: bytes) -> TrozoSubido:
        """Añade un trozo en el desplazamiento exacto; un hueco se rechaza con 400."""

        carpeta = self._carpeta_sesion(subida_id)
        meta = self._meta(carpeta)
        fichero = carpeta / "datos.bin"
        recibido = fichero.stat().st_size
        if offset != recibido:
            raise ValidationFailedError(
                f"El trozo no continúa la subida: se esperaba el desplazamiento {recibido}"
            )
        if not datos:
            raise ValidationFailedError("El trozo está vacío")
        total = meta.get("bytes_total")
        limite = self._settings.media_max_video_origen_bytes
        if isinstance(total, int) and recibido + len(datos) > total:
            raise MediaTooLargeError("Los trozos superan el tamaño declarado")
        if recibido + len(datos) > limite:
            raise MediaTooLargeError("La subida supera el tamaño máximo")
        with fichero.open("ab") as salida:
            salida.write(datos)
        nuevo = recibido + len(datos)
        return TrozoSubido(
            subida_id=subida_id,
            recibido=nuevo,
            total=int(total) if isinstance(total, int) else None,
            completo=isinstance(total, int) and nuevo >= total,
        )

    def descartar_sesion(self, subida_id: str) -> None:
        """DELETE /uploads/{id}: borra los trozos y los metadatos de la sesión."""

        shutil.rmtree(self._carpeta_sesion(subida_id), ignore_errors=True)

    def cerrar_sesion(self, subida_id: str, slug: str) -> ResultadoVideo | ResultadoRetrato:
        """Cierra la sesión y publica el medio; la carpeta se borra siempre."""

        carpeta = self._carpeta_sesion(subida_id)
        meta = self._meta(carpeta)
        if meta.get("slug") != slug:
            raise ValidationFailedError("La subida pertenece a otro personaje")
        fichero = carpeta / "datos.bin"
        if fichero.stat().st_size == 0:
            raise ValidationFailedError("La subida está vacía")
        origen = meta.get("origen") if isinstance(meta.get("origen"), str) else None
        try:
            if meta.get("tipo") == "retrato":
                if fichero.stat().st_size > self._settings.media_max_retrato_bytes:
                    raise MediaTooLargeError("El retrato supera los 8 MB")
                return self.guardar_retrato(slug, fichero.read_bytes(), origen=origen)
            return self.guardar_video(slug, fichero, origen=origen)
        finally:
            shutil.rmtree(carpeta, ignore_errors=True)

    # -- auxiliares ----------------------------------------------------------

    def _carpeta_personaje(self, slug: str) -> Path:
        """Carpeta de medios del personaje, sin enlaces que salgan de ella."""
        if not re.fullmatch(SLUG_PATTERN, slug):
            raise ValidationFailedError("Slug no válido")
        carpeta = self._settings.data_dir.resolve() / "media" / slug
        if carpeta.resolve() != carpeta:
            raise ValidationFailedError("Carpeta de medios no válida")
        carpeta.mkdir(parents=True, exist_ok=True)
        return carpeta

    def _ruta_subida(self, subida_id: str) -> Path:
        """Ruta de una subida por trozos, sin enlaces que salgan de ella."""
        if not PATRON_SUBIDA.fullmatch(subida_id):
            raise ValidationFailedError("Identificador de subida no válido")
        carpeta = self._settings.data_dir.resolve() / "uploads" / subida_id
        if any(
            ruta.resolve() != ruta
            for ruta in (carpeta, carpeta / "datos.bin", carpeta / "meta.json")
        ):
            raise ValidationFailedError("Ruta de subida no válida")
        return carpeta

    def _carpeta_sesion(self, subida_id: str) -> Path:
        """Carpeta de una subida abierta; 404 si ya se cerró."""
        carpeta = self._ruta_subida(subida_id)
        if not carpeta.is_dir():
            raise MediaNotFoundError("La subida no existe o ya se cerró")
        return carpeta

    def _meta(self, carpeta: Path) -> dict[str, Any]:
        """Metadatos de la subida; error si no se pueden leer."""
        try:
            datos = json.loads((carpeta / "meta.json").read_text(encoding="utf-8"))
        except (OSError, ValueError) as exc:
            raise MediaNotFoundError("La subida no tiene metadatos legibles") from exc
        if not isinstance(datos, dict):
            raise MediaNotFoundError("La subida no tiene metadatos legibles")
        return datos

    def _reescalar(self, entrada: Path, salida: Path, info: dict[str, Any]) -> None:
        """Convierte a JPEG y baja el lado mayor a 2048 px sin ampliar."""

        maximo = self._settings.media_max_lado_px
        escala: list[str] = []
        if info["ancho"] > maximo or info["alto"] > maximo:
            escala = [
                "-vf",
                f"scale='min({maximo},iw)':'min({maximo},ih)':force_original_aspect_ratio=decrease",
            ]
        resultado = self._ejecutar(
            [
                self._settings.ffmpeg_bin,
                "-y",
                *_ENTRADA,
                "-i",
                str(entrada.absolute()),
                *escala,
                "-frames:v",
                "1",
                "-q:v",
                "3",
                str(salida.absolute()),
            ]
        )
        if resultado.returncode != 0 or not salida.is_file():
            raise MediaTypeUnsupportedError("No se pudo procesar el retrato")

    def _transcodificar(self, entrada: Path, salida: Path) -> None:
        """H.264/AAC, 4 Mbps, lado mayor 1080 px y faststart para Range."""

        resultado = self._ejecutar(
            [
                self._settings.ffmpeg_bin,
                "-y",
                *_ENTRADA,
                "-i",
                str(entrada.absolute()),
                "-t",
                str(self._settings.video_max_s),
                "-vf",
                "scale=-2:'min(1080,ih)'",
                "-c:v",
                "libx264",
                "-preset",
                "veryfast",
                "-b:v",
                "4M",
                "-maxrate",
                "4M",
                "-bufsize",
                "8M",
                "-pix_fmt",
                "yuv420p",
                "-c:a",
                "aac",
                "-b:a",
                "128k",
                "-movflags",
                "+faststart",
                str(salida.absolute()),
            ]
        )
        if resultado.returncode != 0 or not salida.is_file() or salida.stat().st_size == 0:
            raise VideoUnreadableError("No se pudo transcodificar el vídeo")

    def _generar_poster(self, video: Path, salida: Path, duracion: float) -> None:
        """Primer fotograma útil como póster JPEG."""

        segundo = max(0.0, min(1.0, duracion / 2))
        resultado = self._ejecutar(
            [
                self._settings.ffmpeg_bin,
                "-y",
                "-ss",
                f"{segundo:.2f}",
                *_ENTRADA,
                "-i",
                str(video.absolute()),
                "-frames:v",
                "1",
                "-q:v",
                "3",
                str(salida.absolute()),
            ]
        )
        if resultado.returncode != 0 or not salida.is_file():
            raise VideoUnreadableError("No se pudo generar el póster del vídeo")
