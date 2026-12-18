"""Formato binario ANR1 v2: snapshot del anuario completo (contrato §4.5, issue #14).

Disposición del fichero, todo en big-endian:

    0   cabecera de 32 B
            magic            4 B   b"ANR1"
            version          u8    2
            flags            u8    bit 0: incluye medios
            reservado        u16   0
            record_count     u32   entradas del índice
            index_offset     u64   posición del índice
            manifest_offset  u64   posición del manifiesto JSON
            crc_header       u32   CRC32 de los 28 bytes anteriores
    32  datos de cada entrada, uno detrás de otro y sin relleno
    M   manifiesto JSON en UTF-8 (también es una entrada del índice)
    I   índice: record_count entradas ordenadas por ruta
            ruta_len u16 · ruta UTF-8 · tipo u8 · offset u64 · longitud u64 ·
            crc32 u32 · sha256 32 B
        crc_index u32: CRC32 del índice completo; marca el final del fichero

El índice se lee antes que los datos: si el fichero está truncado o el índice no
cuadra con su CRC, la lectura falla antes de servir un solo byte. Cada entrada se
comprueba con su CRC32 y su sha256 al leerla, y el manifiesto guarda el sha256 del
conjunto (sha256 de las huellas de todas las entradas de datos en orden de ruta).

Este módulo no conoce PostgreSQL, BaseX ni HTTP: solo bytes, rutas y ficheros.
"""

from __future__ import annotations

import hashlib
import json
import os
import struct
import tempfile
import zlib
from collections.abc import Iterable, Iterator
from dataclasses import dataclass
from enum import IntEnum
from pathlib import Path, PurePosixPath
from typing import IO, Any, BinaryIO, Final

from app.core.errors import BinaryCorruptedError

MAGIC: Final[bytes] = b"ANR1"
VERSION: Final[int] = 2
FLAG_MEDIOS: Final[int] = 0x01
TAM_CABECERA: Final[int] = 32
RUTA_MANIFIESTO: Final[str] = "manifest.json"
MAX_RUTA: Final[int] = 512
BLOQUE: Final[int] = 1024 * 1024

_CABECERA = struct.Struct(">4sBBHIQQ")  # 28 B; el CRC va aparte
_CRC = struct.Struct(">I")
_ENTRADA_FIJA = struct.Struct(">BQQI32s")  # tipo, offset, longitud, crc32, sha256
_RUTA_LEN = struct.Struct(">H")


class TipoEntrada(IntEnum):
    """Qué contiene cada entrada; el lector no necesita adivinarlo por la ruta."""

    MANIFIESTO = 0
    CSV = 1
    XML = 2
    MEDIO = 3
    JSON = 4


@dataclass(frozen=True)
class Cabecera:
    """Campos fijos de los 32 B iniciales, sin el CRC que se comprueba al leer."""

    version: int
    flags: int
    record_count: int
    index_offset: int
    manifest_offset: int

    @property
    def incluye_medios(self) -> bool:
        """Bit 0 de `flags`: el snapshot lleva (o no) retratos y vídeos."""

        return bool(self.flags & FLAG_MEDIOS)


@dataclass(frozen=True)
class EntradaIndice:
    """Una fila del índice: dónde está cada fichero empaquetado y su huella."""

    ruta: str
    tipo: TipoEntrada
    offset: int
    longitud: int
    crc32: int
    sha256: str


def validar_ruta(ruta: str) -> str:
    """Acepta solo rutas relativas POSIX sin `..`, sin vacíos y sin barras invertidas.

    Se aplica al escribir y al leer: un snapshot manipulado no puede llevar una ruta
    que escape del directorio de restauración.
    """

    if not ruta or len(ruta.encode("utf-8")) > MAX_RUTA:
        raise BinaryCorruptedError(f"Ruta de entrada vacía o demasiado larga: {ruta[:40]!r}")
    if "\\" in ruta or "\x00" in ruta or ruta.startswith("/") or ":" in ruta:
        raise BinaryCorruptedError(f"Ruta de entrada no permitida: {ruta!r}")
    partes = PurePosixPath(ruta).parts
    if any(parte in ("", ".", "..") for parte in partes) or "/".join(partes) != ruta:
        raise BinaryCorruptedError(f"Ruta de entrada no permitida: {ruta!r}")
    return ruta


def sha256_conjunto(entradas: Iterable[EntradaIndice]) -> str:
    """Huella del conjunto: sha256 de `ruta\\0sha256\\n` de cada entrada de datos."""

    resumen = hashlib.sha256()
    for entrada in sorted(entradas, key=lambda e: e.ruta):
        if entrada.tipo is TipoEntrada.MANIFIESTO:
            continue
        resumen.update(f"{entrada.ruta}\0{entrada.sha256}\n".encode())
    return resumen.hexdigest()


def _empaquetar_cabecera(cabecera: Cabecera) -> bytes:
    """Empaqueta los 28 B de la cabecera y les añade su CRC32 al final."""

    cuerpo = _CABECERA.pack(
        MAGIC,
        cabecera.version,
        cabecera.flags,
        0,
        cabecera.record_count,
        cabecera.index_offset,
        cabecera.manifest_offset,
    )
    return cuerpo + _CRC.pack(zlib.crc32(cuerpo))


def _empaquetar_indice(entradas: list[EntradaIndice]) -> bytes:
    """Empaqueta las entradas ya ordenadas y cierra el índice con su CRC32."""

    partes: list[bytes] = []
    for entrada in entradas:
        ruta = entrada.ruta.encode("utf-8")
        partes.append(_RUTA_LEN.pack(len(ruta)))
        partes.append(ruta)
        partes.append(
            _ENTRADA_FIJA.pack(
                int(entrada.tipo),
                entrada.offset,
                entrada.longitud,
                entrada.crc32,
                bytes.fromhex(entrada.sha256),
            )
        )
    cuerpo = b"".join(partes)
    return cuerpo + _CRC.pack(zlib.crc32(cuerpo))


class EscritorAnr1:
    """Escribe un snapshot en un temporal y lo publica con `os.replace`.

    Uso:
        with EscritorAnr1(destino, incluye_medios=True) as escritor:
            escritor.agregar("csv/personaje.csv", TipoEntrada.CSV, flujo)
            escritor.cerrar(manifiesto)

    Si algo falla antes de `cerrar`, el temporal se borra y el destino no cambia.
    El llamador es responsable de tener el bloqueo de escritor único.
    """

    def __init__(self, destino: Path, *, incluye_medios: bool) -> None:
        """Solo guarda destino y flags; el temporal se abre dentro del `with`."""

        self._destino = destino
        self._flags = FLAG_MEDIOS if incluye_medios else 0
        self._entradas: list[EntradaIndice] = []
        self._rutas: set[str] = set()
        self._fichero: IO[bytes] | None = None
        self._temporal: Path | None = None
        self._publicado = False

    def __enter__(self) -> EscritorAnr1:
        """Abre el temporal junto al destino y deja reservado el hueco de la cabecera."""

        self._destino.parent.mkdir(parents=True, exist_ok=True)
        descriptor, nombre = tempfile.mkstemp(
            prefix=f".{self._destino.name}.", suffix=".tmp", dir=self._destino.parent
        )
        self._temporal = Path(nombre)
        self._fichero = os.fdopen(descriptor, "w+b")
        self._fichero.write(b"\0" * TAM_CABECERA)
        return self

    def __exit__(self, *exc_info: object) -> None:
        """Cierra el fichero y borra el temporal si no se llegó a publicar el snapshot."""

        if self._fichero is not None and not self._fichero.closed:
            self._fichero.close()
        if not self._publicado and self._temporal is not None:
            self._temporal.unlink(missing_ok=True)

    @property
    def entradas(self) -> list[EntradaIndice]:
        """Copia de las entradas registradas hasta el momento."""

        return list(self._entradas)

    def agregar(self, ruta: str, tipo: TipoEntrada, flujo: BinaryIO | Iterable[bytes]) -> None:
        """Copia el flujo por bloques calculando a la vez CRC32 y sha256."""

        if tipo is TipoEntrada.MANIFIESTO:
            raise ValueError("El manifiesto se escribe con cerrar()")
        self._registrar(ruta, tipo, _bloques(flujo))

    def cerrar(self, manifiesto: dict[str, Any]) -> list[EntradaIndice]:
        """Añade manifiesto, índice y cabecera, sincroniza y publica el fichero."""

        fichero = self._abierto()
        manifiesto = dict(manifiesto)
        manifiesto["entradas"] = len(self._entradas)
        manifiesto["sha256_conjunto"] = sha256_conjunto(self._entradas)
        manifiesto["incluye_medios"] = bool(self._flags & FLAG_MEDIOS)
        cuerpo = json.dumps(manifiesto, ensure_ascii=False, sort_keys=True, indent=2)
        manifest_offset = fichero.tell()
        self._registrar(RUTA_MANIFIESTO, TipoEntrada.MANIFIESTO, [cuerpo.encode("utf-8")])

        entradas = sorted(self._entradas, key=lambda e: e.ruta)
        index_offset = fichero.tell()
        fichero.write(_empaquetar_indice(entradas))
        fichero.seek(0)
        fichero.write(
            _empaquetar_cabecera(
                Cabecera(VERSION, self._flags, len(entradas), index_offset, manifest_offset)
            )
        )
        fichero.flush()
        os.fsync(fichero.fileno())
        fichero.close()
        assert self._temporal is not None
        os.replace(self._temporal, self._destino)
        self._publicado = True
        return entradas

    def _registrar(self, ruta: str, tipo: TipoEntrada, bloques: Iterable[bytes]) -> None:
        """Escribe una entrada calculando CRC32, sha256 y longitud al vuelo, sin buffer."""

        validar_ruta(ruta)
        if ruta in self._rutas:
            raise ValueError(f"Ruta repetida en el snapshot: {ruta}")
        fichero = self._abierto()
        offset = fichero.tell()
        crc = 0
        resumen = hashlib.sha256()
        longitud = 0
        for bloque in bloques:
            fichero.write(bloque)
            crc = zlib.crc32(bloque, crc)
            resumen.update(bloque)
            longitud += len(bloque)
        self._rutas.add(ruta)
        self._entradas.append(EntradaIndice(ruta, tipo, offset, longitud, crc, resumen.hexdigest()))

    def _abierto(self) -> IO[bytes]:
        """Devuelve el fichero abierto o falla si se usa fuera del `with`."""

        if self._fichero is None or self._fichero.closed:
            raise RuntimeError("El escritor no está abierto")
        return self._fichero


def _bloques(flujo: BinaryIO | Iterable[bytes]) -> Iterator[bytes]:
    """Normaliza el origen: un flujo con `read` o un iterable de bytes ya troceados."""

    if hasattr(flujo, "read"):
        lector: BinaryIO = flujo  # type: ignore[assignment]
        while bloque := lector.read(BLOQUE):
            yield bloque
    else:
        yield from flujo


class LectorAnr1:
    """Lee un snapshot comprobando cabecera, índice y huella de cada entrada."""

    def __init__(self, ruta: Path) -> None:
        """Abre el fichero y valida cabecera e índice antes de entregar un solo byte."""

        self._ruta = ruta
        self._fichero: BinaryIO = ruta.open("rb")
        try:
            self.tamano = os.fstat(self._fichero.fileno()).st_size
            self.cabecera = self._leer_cabecera()
            self.entradas = self._leer_indice()
        except Exception:
            self._fichero.close()
            raise
        self._por_ruta = {entrada.ruta: entrada for entrada in self.entradas}

    def __enter__(self) -> LectorAnr1:
        """El lector ya está abierto: el `with` solo garantiza el cierre."""

        return self

    def __exit__(self, *exc_info: object) -> None:
        """Cierra el fichero al salir del `with`."""

        self.cerrar()

    def cerrar(self) -> None:
        """Cierra el descriptor del snapshot."""

        self._fichero.close()

    def entrada(self, ruta: str) -> EntradaIndice | None:
        """Entrada del índice con esa ruta, o `None` si el snapshot no la lleva."""

        return self._por_ruta.get(ruta)

    def manifiesto(self) -> dict[str, Any]:
        """Manifiesto JSON del snapshot, leído y verificado como una entrada más."""

        entrada = self._por_ruta.get(RUTA_MANIFIESTO)
        if entrada is None or entrada.tipo is not TipoEntrada.MANIFIESTO:
            raise BinaryCorruptedError("El snapshot no tiene manifiesto")
        try:
            datos = json.loads(self.leer(entrada).decode("utf-8"))
        except (UnicodeDecodeError, json.JSONDecodeError) as exc:
            raise BinaryCorruptedError("El manifiesto no es JSON válido") from exc
        if not isinstance(datos, dict):
            raise BinaryCorruptedError("El manifiesto no es un objeto JSON")
        return datos

    def leer(self, entrada: EntradaIndice) -> bytes:
        """Devuelve los bytes de la entrada; falla sin datos parciales si no cuadran."""

        return b"".join(self.flujo(entrada))

    def flujo(self, entrada: EntradaIndice) -> Iterator[bytes]:
        """Verifica la entrada completa y, solo si es correcta, la entrega por bloques.

        Recorre el contenido dos veces para no tener que cargar un vídeo entero en
        memoria y no entregar nunca un byte de una entrada corrupta.
        """

        self.verificar_entrada(entrada)
        yield from self._trozos(entrada)

    def verificar_entrada(self, entrada: EntradaIndice) -> None:
        """Relee la entrada y compara CRC32 y sha256 con lo que dice el índice."""

        crc = 0
        resumen = hashlib.sha256()
        for bloque in self._trozos(entrada):
            crc = zlib.crc32(bloque, crc)
            resumen.update(bloque)
        if crc != entrada.crc32 or resumen.hexdigest() != entrada.sha256:
            raise BinaryCorruptedError(f"La entrada '{entrada.ruta}' no cuadra con su CRC32")

    def verificar(self) -> list[str]:
        """Comprueba todas las entradas y el sha256 del conjunto; devuelve las erróneas."""

        erroneas: list[str] = []
        for entrada in self.entradas:
            try:
                self.verificar_entrada(entrada)
            except BinaryCorruptedError:
                erroneas.append(entrada.ruta)
        if not erroneas:
            esperado = self.manifiesto().get("sha256_conjunto")
            if esperado != sha256_conjunto(self.entradas):
                erroneas.append(RUTA_MANIFIESTO)
        return erroneas

    def _trozos(self, entrada: EntradaIndice) -> Iterator[bytes]:
        """Bloques de la entrada a partir de su offset; si se acaba el fichero, error."""

        self._fichero.seek(entrada.offset)
        pendiente = entrada.longitud
        while pendiente > 0:
            bloque = self._fichero.read(min(BLOQUE, pendiente))
            if not bloque:
                raise BinaryCorruptedError(f"La entrada '{entrada.ruta}' está truncada")
            pendiente -= len(bloque)
            yield bloque

    def _leer_cabecera(self) -> Cabecera:
        """Lee los 32 B y comprueba magic, CRC, versión, bits reservados y offsets."""

        crudo = self._fichero.read(TAM_CABECERA)
        if len(crudo) < TAM_CABECERA:
            raise BinaryCorruptedError("Cabecera ANR1 incompleta")
        magic, version, flags, reservado, count, index_offset, manifest_offset = _CABECERA.unpack(
            crudo[: _CABECERA.size]
        )
        if magic != MAGIC:
            raise BinaryCorruptedError("No es un fichero ANR1")
        (crc_header,) = _CRC.unpack(crudo[_CABECERA.size :])
        if crc_header != zlib.crc32(crudo[: _CABECERA.size]):
            raise BinaryCorruptedError("La cabecera ANR1 no cuadra con su CRC32")
        if version != VERSION:
            raise BinaryCorruptedError(f"Versión de ANR1 no soportada: {version}")
        if reservado != 0 or flags & ~FLAG_MEDIOS:
            raise BinaryCorruptedError("Cabecera ANR1 con bits reservados")
        if not TAM_CABECERA <= manifest_offset <= index_offset <= self.tamano:
            raise BinaryCorruptedError("Snapshot truncado: el índice queda fuera del fichero")
        return Cabecera(version, flags, count, index_offset, manifest_offset)

    def _leer_indice(self) -> list[EntradaIndice]:
        """Lee el índice, valida su CRC y comprueba que cada entrada cae en la zona de datos."""

        cab = self.cabecera
        self._fichero.seek(cab.index_offset)
        crudo = self._fichero.read(self.tamano - cab.index_offset)
        if len(crudo) < _CRC.size:
            raise BinaryCorruptedError("Snapshot truncado: falta el índice")
        cuerpo, (crc_index,) = crudo[: -_CRC.size], _CRC.unpack(crudo[-_CRC.size :])
        if zlib.crc32(cuerpo) != crc_index:
            raise BinaryCorruptedError("Snapshot truncado o índice alterado")

        entradas: list[EntradaIndice] = []
        pos = 0
        try:
            for _ in range(cab.record_count):
                (ruta_len,) = _RUTA_LEN.unpack_from(cuerpo, pos)
                pos += _RUTA_LEN.size
                ruta = validar_ruta(cuerpo[pos : pos + ruta_len].decode("utf-8"))
                pos += ruta_len
                tipo, offset, longitud, crc, sha = _ENTRADA_FIJA.unpack_from(cuerpo, pos)
                pos += _ENTRADA_FIJA.size
                entradas.append(
                    EntradaIndice(ruta, TipoEntrada(tipo), offset, longitud, crc, sha.hex())
                )
        except (struct.error, UnicodeDecodeError, ValueError) as exc:
            raise BinaryCorruptedError("Índice ANR1 ilegible") from exc
        if pos != len(cuerpo):
            raise BinaryCorruptedError("Índice ANR1 con bytes sobrantes")
        if len({entrada.ruta for entrada in entradas}) != len(entradas):
            raise BinaryCorruptedError("El índice ANR1 contiene rutas duplicadas")
        for entrada in entradas:
            limite = cab.index_offset
            if entrada.offset < TAM_CABECERA or entrada.offset + entrada.longitud > limite:
                raise BinaryCorruptedError(f"La entrada '{entrada.ruta}' sale de la zona de datos")
        return entradas
