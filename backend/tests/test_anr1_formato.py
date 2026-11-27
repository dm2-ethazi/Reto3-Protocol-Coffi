"""Formato ANR1 v2: ida y vuelta, índice, CRC32 y rutas (T-03, T-04 del contrato)."""

import struct
import zlib
from pathlib import Path

import pytest

from app.core.errors import BinaryCorruptedError
from app.repositories import anr1
from app.repositories.anr1 import (
    RUTA_MANIFIESTO,
    TAM_CABECERA,
    EscritorAnr1,
    LectorAnr1,
    TipoEntrada,
    validar_ruta,
)


def _contenido(i: int) -> bytes:
    return f"medio-{i:03d}|".encode() * (i * 37 + 1)


def _escribir(destino: Path, n: int = 3, *, medios: bool = True) -> None:
    with EscritorAnr1(destino, incluye_medios=medios) as escritor:
        for i in range(n):
            escritor.agregar(f"media/p-{i:03d}/retrato.jpg", TipoEntrada.MEDIO, [_contenido(i)])
        escritor.cerrar({"formato": "ANR1"})


def _alterar_byte(ruta: Path, posicion: int) -> None:
    datos = bytearray(ruta.read_bytes())
    datos[posicion] ^= 0xFF
    ruta.write_bytes(bytes(datos))


def test_t03_cien_entradas_ida_y_vuelta_y_acceso_por_indice(tmp_path: Path) -> None:
    destino = tmp_path / "s.anr"
    _escribir(destino, 100)

    with LectorAnr1(destino) as lector:
        assert lector.cabecera.version == 2
        assert lector.cabecera.incluye_medios is True
        assert lector.cabecera.record_count == 101  # 100 medios + manifiesto
        assert lector.verificar() == []
        for i in range(100):
            entrada = lector.entrada(f"media/p-{i:03d}/retrato.jpg")
            assert entrada is not None
            assert lector.leer(entrada) == _contenido(i)
        ultima = lector.entrada("media/p-099/retrato.jpg")
        assert ultima is not None and ultima.tipo is TipoEntrada.MEDIO
        assert lector.leer(ultima) == _contenido(99)
        manifiesto = lector.manifiesto()
    assert manifiesto["entradas"] == 100
    assert manifiesto["incluye_medios"] is True
    assert len(manifiesto["sha256_conjunto"]) == 64


def test_t04_un_byte_alterado_da_binary_corrupted_con_la_entrada(tmp_path: Path) -> None:
    destino = tmp_path / "s.anr"
    _escribir(destino, 5)
    with LectorAnr1(destino) as lector:
        objetivo = lector.entrada("media/p-003/retrato.jpg")
        assert objetivo is not None
    _alterar_byte(destino, objetivo.offset + 2)

    with LectorAnr1(destino) as lector:
        assert lector.verificar() == ["media/p-003/retrato.jpg"]
        with pytest.raises(BinaryCorruptedError, match="p-003"):
            lector.leer(objetivo)
        sana = lector.entrada("media/p-001/retrato.jpg")
        assert sana is not None
        assert lector.leer(sana) == _contenido(1)


def test_flujo_no_entrega_bytes_de_una_entrada_corrupta(tmp_path: Path) -> None:
    destino = tmp_path / "s.anr"
    _escribir(destino, 2)
    with LectorAnr1(destino) as lector:
        entrada = lector.entrada("media/p-001/retrato.jpg")
    assert entrada is not None
    _alterar_byte(destino, entrada.offset + entrada.longitud - 1)
    recibidos: list[bytes] = []
    with LectorAnr1(destino) as lector, pytest.raises(BinaryCorruptedError):
        for bloque in lector.flujo(entrada):
            recibidos.append(bloque)
    assert recibidos == []


def test_cabecera_alterada_se_detecta_por_su_crc(tmp_path: Path) -> None:
    destino = tmp_path / "s.anr"
    _escribir(destino)
    _alterar_byte(destino, 9)
    with pytest.raises(BinaryCorruptedError, match="cabecera"):
        LectorAnr1(destino)


def test_magic_incorrecto(tmp_path: Path) -> None:
    destino = tmp_path / "s.anr"
    destino.write_bytes(b"ZIP!" + b"\0" * 60)
    with pytest.raises(BinaryCorruptedError, match="No es un fichero ANR1"):
        LectorAnr1(destino)


def test_fichero_demasiado_corto(tmp_path: Path) -> None:
    destino = tmp_path / "s.anr"
    destino.write_bytes(b"ANR1")
    with pytest.raises(BinaryCorruptedError, match="incompleta"):
        LectorAnr1(destino)


def _reescribir_cabecera(destino: Path, **cambios: int) -> None:
    datos = bytearray(destino.read_bytes())
    campos = dict(
        zip(
            ("magic", "version", "flags", "reservado", "count", "index", "manifest"),
            struct.unpack(">4sBBHIQQ", datos[:28]),
            strict=True,
        )
    )
    campos.update(cambios)
    cuerpo = struct.pack(">4sBBHIQQ", *campos.values())
    datos[:32] = cuerpo + struct.pack(">I", zlib.crc32(cuerpo))
    destino.write_bytes(bytes(datos))


def test_version_desconocida(tmp_path: Path) -> None:
    destino = tmp_path / "s.anr"
    _escribir(destino)
    _reescribir_cabecera(destino, version=3)
    with pytest.raises(BinaryCorruptedError, match="Versión de ANR1 no soportada: 3"):
        LectorAnr1(destino)


def test_bits_reservados(tmp_path: Path) -> None:
    destino = tmp_path / "s.anr"
    _escribir(destino)
    _reescribir_cabecera(destino, flags=0x80)
    with pytest.raises(BinaryCorruptedError, match="reservados"):
        LectorAnr1(destino)


def test_indice_fuera_del_fichero(tmp_path: Path) -> None:
    destino = tmp_path / "s.anr"
    _escribir(destino)
    _reescribir_cabecera(destino, index=10**9)
    with pytest.raises(BinaryCorruptedError, match="truncado"):
        LectorAnr1(destino)


def test_snapshot_truncado(tmp_path: Path) -> None:
    destino = tmp_path / "s.anr"
    _escribir(destino)
    datos = destino.read_bytes()
    destino.write_bytes(datos[:-10])
    with pytest.raises(BinaryCorruptedError, match="truncado"):
        LectorAnr1(destino)


def test_truncado_hasta_el_indice(tmp_path: Path) -> None:
    destino = tmp_path / "s.anr"
    _escribir(destino)
    with LectorAnr1(destino) as lector:
        index_offset = lector.cabecera.index_offset
    destino.write_bytes(destino.read_bytes()[: index_offset + 2])
    with pytest.raises(BinaryCorruptedError, match="falta el índice"):
        LectorAnr1(destino)


def test_indice_con_crc_bueno_pero_mal_formado(tmp_path: Path) -> None:
    destino = tmp_path / "s.anr"
    _escribir(destino, 1)
    _reescribir_cabecera(destino, count=5)
    with pytest.raises(BinaryCorruptedError, match="ilegible"):
        LectorAnr1(destino)


def test_indice_con_bytes_sobrantes(tmp_path: Path) -> None:
    destino = tmp_path / "s.anr"
    _escribir(destino, 2)
    _reescribir_cabecera(destino, count=1)
    with pytest.raises(BinaryCorruptedError, match="sobrantes"):
        LectorAnr1(destino)


def test_entrada_que_sale_de_la_zona_de_datos(tmp_path: Path) -> None:
    destino = tmp_path / "s.anr"
    with EscritorAnr1(destino, incluye_medios=False) as escritor:
        escritor.agregar("csv/casa.csv", TipoEntrada.CSV, [b"nombre\n"])
        escritor.cerrar({})
    datos = bytearray(destino.read_bytes())
    with LectorAnr1(destino) as lector:
        index_offset = lector.cabecera.index_offset
    # Primera entrada (csv/casa.csv): ruta_len + ruta + tipo, y después el offset u64.
    pos = index_offset + 2 + len("csv/casa.csv") + 1
    datos[pos : pos + 8] = struct.pack(">Q", 4)
    cuerpo = bytes(datos[index_offset:-4])
    datos[-4:] = struct.pack(">I", zlib.crc32(cuerpo))
    destino.write_bytes(bytes(datos))
    with pytest.raises(BinaryCorruptedError, match="zona de datos"):
        LectorAnr1(destino)


def test_entrada_truncada_al_leer(tmp_path: Path) -> None:
    destino = tmp_path / "s.anr"
    _escribir(destino, 1)
    with LectorAnr1(destino) as lector:
        entrada = lector.entrada("media/p-000/retrato.jpg")
        assert entrada is not None
        falsa = anr1.EntradaIndice(
            entrada.ruta, entrada.tipo, lector.tamano - 2, 10, entrada.crc32, entrada.sha256
        )
        with pytest.raises(BinaryCorruptedError, match="truncada"):
            lector.leer(falsa)


def test_manifiesto_ausente_o_invalido(tmp_path: Path, monkeypatch: pytest.MonkeyPatch) -> None:
    destino = tmp_path / "s.anr"
    _escribir(destino, 1)
    with LectorAnr1(destino) as lector:
        lector._por_ruta.pop(RUTA_MANIFIESTO)
        with pytest.raises(BinaryCorruptedError, match="manifiesto"):
            lector.manifiesto()

    with LectorAnr1(destino) as lector:
        monkeypatch.setattr(lector, "leer", lambda _e: b"[1, 2]")
        with pytest.raises(BinaryCorruptedError, match="objeto JSON"):
            lector.manifiesto()
        monkeypatch.setattr(lector, "leer", lambda _e: b"\xff")
        with pytest.raises(BinaryCorruptedError, match="JSON válido"):
            lector.manifiesto()


def test_sha256_del_conjunto_descuadrado(tmp_path: Path, monkeypatch: pytest.MonkeyPatch) -> None:
    destino = tmp_path / "s.anr"
    _escribir(destino, 2)
    monkeypatch.setattr(anr1, "sha256_conjunto", lambda _e: "0" * 64)
    with LectorAnr1(destino) as lector:
        assert lector.verificar() == [RUTA_MANIFIESTO]


def test_flags_sin_medios_y_flujo_desde_fichero(tmp_path: Path) -> None:
    origen = tmp_path / "personaje.csv"
    origen.write_bytes(b"slug\nharry-potter\n" * 1000)
    destino = tmp_path / "s.anr"
    with EscritorAnr1(destino, incluye_medios=False) as escritor, origen.open("rb") as flujo:
        escritor.agregar("csv/personaje.csv", TipoEntrada.CSV, flujo)
        escritor.cerrar({})
    with LectorAnr1(destino) as lector:
        assert lector.cabecera.incluye_medios is False
        entrada = lector.entrada("csv/personaje.csv")
        assert entrada is not None
        assert lector.leer(entrada) == origen.read_bytes()
        assert entrada.offset == TAM_CABECERA


@pytest.mark.parametrize(
    "ruta",
    ["", "../fuera", "a/../../b", "/etc/passwd", "a\\b", "a//b", "./a", "C:/x", "a/", "x\x00y"],
)
def test_rutas_no_permitidas(ruta: str) -> None:
    with pytest.raises(BinaryCorruptedError):
        validar_ruta(ruta)


def test_ruta_demasiado_larga() -> None:
    with pytest.raises(BinaryCorruptedError):
        validar_ruta("a" * 600)


def test_rutas_permitidas() -> None:
    assert validar_ruta("xml/gryffindor/harry-potter.xml") == "xml/gryffindor/harry-potter.xml"


def test_ruta_repetida_y_manifiesto_por_agregar(tmp_path: Path) -> None:
    destino = tmp_path / "s.anr"
    with EscritorAnr1(destino, incluye_medios=False) as escritor:
        escritor.agregar("csv/casa.csv", TipoEntrada.CSV, [b"x"])
        with pytest.raises(ValueError, match="repetida"):
            escritor.agregar("csv/casa.csv", TipoEntrada.CSV, [b"y"])
        with pytest.raises(ValueError, match="manifiesto"):
            escritor.agregar("otro.json", TipoEntrada.MANIFIESTO, [b"{}"])


def test_fallo_a_medias_no_publica_ni_deja_temporales(tmp_path: Path) -> None:
    destino = tmp_path / "s.anr"
    _escribir(destino, 1)
    anterior = destino.read_bytes()

    def rota() -> list[bytes]:
        raise OSError("disco lleno")

    with pytest.raises(OSError), EscritorAnr1(destino, incluye_medios=True) as escritor:
        escritor.agregar("csv/casa.csv", TipoEntrada.CSV, [b"nombre\n"])
        escritor.agregar("csv/medio.csv", TipoEntrada.CSV, rota())

    assert destino.read_bytes() == anterior
    assert sorted(p.name for p in tmp_path.iterdir()) == ["s.anr"]


def test_escritor_cerrado_no_admite_mas(tmp_path: Path) -> None:
    escritor = EscritorAnr1(tmp_path / "s.anr", incluye_medios=False)
    with pytest.raises(RuntimeError):
        escritor.agregar("csv/casa.csv", TipoEntrada.CSV, [b"x"])
