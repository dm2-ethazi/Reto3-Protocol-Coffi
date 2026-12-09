"""Descarga de PotterDB y evidencia cruda (contrato §4.2 paso 1, issue #8).

Recorre `https://api.potterdb.com/v1/characters` con paginación JSON:API
(`page[size]=100`), tiempo límite de 10 s y tres reintentos con espera creciente. Cada
página se guarda tal cual llega, con su sha256 y su fecha, en `data/raw/potterdb/`, y solo
se procesa la que cambia. La evidencia no se sobrescribe: cada ejecución escribe en su
propia carpeta y el índice apunta a la última copia de cada página.
"""

import hashlib
import json
import logging
import os
import time
from collections.abc import Iterator, Mapping
from dataclasses import dataclass
from datetime import UTC, datetime
from pathlib import Path
from typing import Any, Final
from uuid import UUID

import httpx

from app.core.errors import PotterDbUnavailableError

logger = logging.getLogger("anuario.importacion")

#: §4.2: cien personajes por página.
TAMANO_PAGINA: Final[int] = 100

#: Nombre del índice que guarda el sha256 y la fecha de la última copia de cada página.
INDICE: Final[str] = "indice.json"

#: Tope de una imagen de la fuente; el retrato publicado admite 8 MB.
MAX_IMAGEN_BYTES: Final[int] = 8 * 1024 * 1024


@dataclass(frozen=True)
class PaginaCruda:
    """Página descargada: sus bytes originales, su sha256 y los recursos deserializados."""

    numero: int
    sha256: str
    recursos: list[Mapping[str, Any]]
    sin_cambios: bool


class EvidenciaCruda:
    """Páginas JSON de PotterDB con su sha256 y su fecha (§4.2 paso 1).

    El índice solo se escribe en `confirmar`, cuando la transacción ya ha confirmado: una
    importación fallida no deja páginas marcadas como leídas.
    """

    def __init__(self, directorio: Path) -> None:
        """Guarda el directorio de evidencia y deja vacía la lista de páginas pendientes."""

        self._directorio = directorio
        self._pendientes: dict[str, dict[str, str]] = {}

    @property
    def directorio(self) -> Path:
        """Raíz de `data/raw/potterdb`, donde vive cada ejecución en su carpeta."""

        return self._directorio

    def _indice(self) -> dict[str, dict[str, str]]:
        """Índice de la última copia de cada página; un fichero ilegible se trata como vacío."""

        ruta = self._directorio / INDICE
        if not ruta.exists():
            return {}
        try:
            datos = json.loads(ruta.read_text(encoding="utf-8"))
        except (OSError, ValueError):
            logger.warning("indice_evidencia_ilegible", extra={"ruta": str(ruta)})
            return {}
        paginas = datos.get("paginas") if isinstance(datos, dict) else None
        if not isinstance(paginas, dict):
            return {}
        return {str(clave): valor for clave, valor in paginas.items() if isinstance(valor, dict)}

    def guardar(self, import_id: UUID, numero: int, contenido: bytes) -> tuple[str, bool]:
        """Guarda la página si cambió y devuelve `(sha256, hay_que_procesarla)`."""

        sha = hashlib.sha256(contenido).hexdigest()
        if self._indice().get(str(numero), {}).get("sha256") == sha:
            return sha, False

        carpeta = self._directorio / str(import_id)
        carpeta.mkdir(parents=True, exist_ok=True)
        fichero = carpeta / f"pagina-{numero:04d}.json"
        fichero.write_bytes(contenido)
        self._pendientes[str(numero)] = {
            "sha256": sha,
            "fichero": f"{import_id}/{fichero.name}",
            "descargada_en": datetime.now(UTC).isoformat(),
        }
        return sha, True

    def confirmar(self) -> None:
        """Fija en el índice las páginas guardadas, con escritura atómica."""

        if not self._pendientes:
            return
        indice = self._indice()
        indice.update(self._pendientes)
        self._pendientes.clear()

        ruta = self._directorio / INDICE
        ruta.parent.mkdir(parents=True, exist_ok=True)
        temporal = ruta.with_suffix(".tmp")
        temporal.write_text(
            json.dumps({"paginas": indice}, ensure_ascii=False, indent=2, sort_keys=True),
            encoding="utf-8",
        )
        os.replace(temporal, ruta)


class ImportadorPotterDb:
    """Cliente de PotterDB: paginación, reintentos y evidencia; nunca escribe en la base."""

    def __init__(
        self,
        cliente: httpx.Client,
        evidencia: EvidenciaCruda,
        *,
        reintentos: int = 3,
        espera_s: float = 0.5,
    ) -> None:
        """Guarda cliente, evidencia y política de reintentos (siempre al menos uno)."""

        self._cliente = cliente
        self._evidencia = evidencia
        self._reintentos = max(reintentos, 1)
        self._espera_s = espera_s

    def paginas(self, import_id: UUID) -> Iterator[PaginaCruda]:
        """Recorre las páginas de `characters` hasta la última que anuncia la fuente."""

        numero = 1
        while True:
            contenido = self._pedir(numero)
            datos = json.loads(contenido)
            recursos = [recurso for recurso in datos["data"] if isinstance(recurso, Mapping)]
            sha, cambiada = self._evidencia.guardar(import_id, numero, contenido)
            yield PaginaCruda(
                numero=numero,
                sha256=sha,
                recursos=recursos,
                sin_cambios=not cambiada,
            )
            if not recursos or self._ultima(numero, datos):
                return
            numero += 1

    def imagen(self, url: str) -> bytes | None:
        """Bytes de un retrato de PotterDB, o None si no es una imagen razonable.

        La URL viene de la fuente y se acepta como absoluta; se comprueba el
        `Content-Type` real y el tamaño antes de devolver nada para que el importador no
        guarde un HTML de error como si fuera un retrato.
        """

        try:
            # Las imágenes llegan de static.wikia.nocookie.net, que exige un Referer de
            # PotterDB: sin él responde 403 con un reto de Cloudflare.
            respuesta = self._cliente.get(url, headers={"Referer": "https://potterdb.com/"})
            respuesta.raise_for_status()
        except httpx.HTTPError as exc:
            logger.warning("retrato_fuente_error", extra={"motivo": type(exc).__name__})
            return None
        tipo = respuesta.headers.get("content-type", "").split(";", 1)[0].strip().lower()
        if not tipo.startswith("image/"):
            logger.warning("retrato_fuente_no_imagen", extra={"content_type": tipo})
            return None
        contenido = respuesta.content
        if not contenido or len(contenido) > MAX_IMAGEN_BYTES:
            return None
        return contenido

    def confirmar(self) -> None:
        """Marca la evidencia como procesada; lo llama quien ya confirmó la transacción."""

        self._evidencia.confirmar()

    def cerrar(self) -> None:
        """Cierra el cliente HTTP; lo llama la ruta al terminar la importación."""

        self._cliente.close()

    def _ultima(self, numero: int, datos: Mapping[str, Any]) -> bool:
        """Fin de la paginación: manda `meta.pagination.last`, después `links.next`."""

        meta = datos.get("meta")
        paginacion = meta.get("pagination") if isinstance(meta, Mapping) else None
        if isinstance(paginacion, Mapping):
            ultima = paginacion.get("last")
            if isinstance(ultima, int):
                return numero >= ultima
        enlaces = datos.get("links")
        if isinstance(enlaces, Mapping):
            return enlaces.get("next") is None
        return True

    def _pedir(self, numero: int) -> bytes:
        """Pide una página con tres reintentos de espera creciente; si no, 502."""

        parametros = {"page[size]": TAMANO_PAGINA, "page[number]": numero}
        motivo = ""
        for intento in range(self._reintentos):
            if intento:
                time.sleep(self._espera_s * 2 ** (intento - 1))
            try:
                respuesta = self._cliente.get("characters", params=parametros)
                respuesta.raise_for_status()
                datos = respuesta.json()
            except (httpx.HTTPError, ValueError) as exc:
                motivo = str(exc)
            else:
                if isinstance(datos, dict) and isinstance(datos.get("data"), list):
                    return respuesta.content
                motivo = "el JSON no trae una lista en data"
            logger.warning(
                "potterdb_reintento",
                extra={"pagina": numero, "intento": intento + 1, "motivo": motivo},
            )
        raise PotterDbUnavailableError(
            f"PotterDB no devuelve la página {numero} después de {self._reintentos} intentos"
            f": {motivo}"
        )
