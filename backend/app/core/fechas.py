"""Limpieza de fechas y lugares de PotterDB (`born`, `died`) al formato del anuario.

La fuente mezcla fechas exactas, rangos, aproximaciones y el lugar o la edad en el mismo
texto: «31 July 1980», «Between 1 September 1883 and 31 August 1884, Mould-on-the-Wold,
England (presumably)» o «27 July 1997 (aged at least 38), South England, Great Britain».

El resultado es un texto uniforme: fecha ISO (`1980-07-31`, rango `1883-09-01/1884-08-31`,
mes `1942-09`, año `1980`), fechas vagas en español (`antes de 1980`, `siglo XV`,
`entre 1942 y 1943`), lugar tras ` · ` y edad al final entre paréntesis.
"""

from __future__ import annotations

import re
import unicodedata
from typing import Any, Final

from app.core.limpieza import texto

_MESES: Final[dict[str, int]] = {
    "january": 1,
    "february": 2,
    "march": 3,
    "april": 4,
    "may": 5,
    "june": 6,
    "july": 7,
    "august": 8,
    "september": 9,
    "october": 10,
    "november": 11,
    "december": 12,
}

_MESES_ES: Final[dict[int, str]] = {
    1: "enero",
    2: "febrero",
    3: "marzo",
    4: "abril",
    5: "mayo",
    6: "junio",
    7: "julio",
    8: "agosto",
    9: "septiembre",
    10: "octubre",
    11: "noviembre",
    12: "diciembre",
}

_ESTACIONES: Final[dict[str, str]] = {
    "spring": "primavera",
    "summer": "verano",
    "autumn": "otoño",
    "fall": "otoño",
    "winter": "invierno",
}

_ROMANOS: Final[tuple[tuple[int, str], ...]] = (
    (1000, "M"),
    (900, "CM"),
    (500, "D"),
    (400, "CD"),
    (100, "C"),
    (90, "XC"),
    (50, "L"),
    (40, "XL"),
    (10, "X"),
    (9, "IX"),
    (5, "V"),
    (4, "IV"),
    (1, "I"),
)

_MES = "|".join(_MESES)
_FECHA_EXACTA: Final[re.Pattern[str]] = re.compile(
    rf"^(?P<dia>\d{{1,2}})(?:st|nd|rd|th)?\s+(?P<mes>{_MES})\s+(?P<anio>\d{{3,4}})$",
    re.IGNORECASE,
)
_MES_ANIO: Final[re.Pattern[str]] = re.compile(
    rf"^(?P<mes>{_MES})\s+(?P<anio>\d{{3,4}})$", re.IGNORECASE
)
_SOLO_ANIO: Final[re.Pattern[str]] = re.compile(r"^(?P<anio>\d{3,4})$")
_DIA = r"(?:\d{1,2})(?:st|nd|rd|th)?"
_FECHA_CORTA = rf"(?:(?:{_DIA})\s+)?(?:(?:{_MES})\s+)?\d{{3,4}}"
_ENTRE_DOS: Final[re.Pattern[str]] = re.compile(
    rf"^between\s+(?P<a>{_FECHA_CORTA})\s+and\s+(?P<b>{_FECHA_CORTA})$", re.IGNORECASE
)
_DIA_Y_MES: Final[re.Pattern[str]] = re.compile(
    rf"^between\s+(?P<dia1>\d{{1,2}})\s+and\s+(?P<dia2>\d{{1,2}})\s+"
    rf"(?P<mes>{_MES})\s+(?P<anio>\d{{3,4}})$",
    re.IGNORECASE,
)
_ANTES: Final[re.Pattern[str]] = re.compile(
    r"^(?:in or before|before|prior to|pre)[\s-]+(?P<resto>.+)$", re.IGNORECASE
)
_O_ANTES: Final[re.Pattern[str]] = re.compile(r"^(?P<resto>.+?)\s+or earlier$", re.IGNORECASE)
_DECADA: Final[re.Pattern[str]] = re.compile(r"^(?P<anio>\d{2,4})s$")
_SIGLO: Final[re.Pattern[str]] = re.compile(
    r"^(?P<ord>\d{1,2})(?:st|nd|rd|th)\s+century$", re.IGNORECASE
)
_ANIO_O_ANIO: Final[re.Pattern[str]] = re.compile(r"^(?P<a>\d{3,4})\s+or\s+(?P<b>\d{3,4})$")
_EDAD: Final[re.Pattern[str]] = re.compile(r"\(aged\s+(?P<edad>[^)]+)\)", re.IGNORECASE)
_PRESUNTAMENTE: Final[re.Pattern[str]] = re.compile(r"\s*\(presumably\)\s*", re.IGNORECASE)


def _romano(numero: int) -> str:
    """Número entero a romano en mayúsculas: 15 → XV."""

    resultado = []
    for valor, letra in _ROMANOS:
        while numero >= valor:
            resultado.append(letra)
            numero -= valor
    return "".join(resultado)


def _mes_numero(nombre: str) -> int | None:
    """Número del mes por su nombre; None si no se reconoce."""
    return _MESES.get(nombre.casefold())


def _parte_iso(parte: str) -> str | None:
    """Una parte de fecha a ISO: día `Y-M-D`, mes `Y-M`o año `Y`; None si es vaga."""

    parte = " ".join(parte.replace(",", " ").split())
    exacta = _FECHA_EXACTA.match(parte)
    if exacta:
        mes = _mes_numero(exacta.group("mes"))
        dia = int(exacta.group("dia"))
        anio = int(exacta.group("anio"))
        if mes is not None and 1 <= dia <= 31:
            return f"{anio:04d}-{mes:02d}-{dia:02d}"
        return None
    mes_anio = _MES_ANIO.match(parte)
    if mes_anio:
        mes = _mes_numero(mes_anio.group("mes"))
        if mes is not None:
            return f"{int(mes_anio.group('anio')):04d}-{mes:02d}"
        return None
    solo = _SOLO_ANIO.match(parte)
    if solo:
        return f"{int(solo.group('anio')):04d}"
    return None


def _vaga(parte: str) -> str:
    """Texto vago en español: estación, mes o año sueltos se conservan legibles."""

    parte = " ".join(parte.replace(",", " ").split())
    estacion = re.match(
        r"^(?P<cuando>early|late|mid)?\s*(?P<estacion>spring|summer|autumn|fall|winter)"
        r"\s+(?P<anio>\d{3,4})$",
        parte,
        re.IGNORECASE,
    )
    if estacion:
        nombre = _ESTACIONES[estacion.group("estacion").casefold()]
        cuando = (estacion.group("cuando") or "").casefold()
        prefijo = {"early": "principios de ", "late": "finales de ", "mid": "mediados de "}.get(
            cuando, ""
        )
        return f"{prefijo}{nombre} de {estacion.group('anio')}"
    mes_anio = _MES_ANIO.match(parte)
    if mes_anio:
        mes = _mes_numero(mes_anio.group("mes"))
        if mes is not None:
            return f"{_MESES_ES[mes]} de {mes_anio.group('anio')}"
    return parte


def _fecha(frase: str) -> str:
    """Convierte la parte de fecha (sin lugar ni edad) al formato uniforme."""

    crudo = " ".join(frase.strip().split())
    if not crudo:
        return ""
    minus = crudo.casefold()
    if minus in ("middle ages", "mediaeval", "medieval"):
        return "Edad Media"
    if minus in ("unknown", "unknown date"):
        return "fecha desconocida"

    dia_y_mes = _DIA_Y_MES.match(crudo)
    if dia_y_mes:
        mes = _mes_numero(dia_y_mes.group("mes"))
        if mes is not None:
            anio = int(dia_y_mes.group("anio"))
            dia1 = int(dia_y_mes.group("dia1"))
            dia2 = int(dia_y_mes.group("dia2"))
            return f"{anio:04d}-{mes:02d}-{dia1:02d}/{anio:04d}-{mes:02d}-{dia2:02d}"

    entre = _ENTRE_DOS.match(crudo)
    if entre:
        iso_a = _parte_iso(entre.group("a"))
        iso_b = _parte_iso(entre.group("b"))
        if iso_a is not None and iso_b is not None:
            return f"{iso_a}/{iso_b}"
        return f"entre {_vaga(entre.group('a')).casefold()} y {_vaga(entre.group('b'))}"

    antes = _ANTES.match(crudo)
    if antes:
        resto = antes.group("resto").strip()
        iso = _parte_iso(resto)
        if iso is None:
            decada = _DECADA.match(resto)
            if decada:
                return f"antes de los años {decada.group('anio')}"
            return f"antes de {_vaga(resto)}"
        return f"antes de {iso}"

    o_antes = _O_ANTES.match(crudo)
    if o_antes:
        resto = o_antes.group("resto").strip()
        iso = _parte_iso(resto)
        return f"antes de {iso if iso is not None else _vaga(resto)}"

    dos_anios = _ANIO_O_ANIO.match(crudo)
    if dos_anios:
        return f"{int(dos_anios.group('a')):04d} o {int(dos_anios.group('b')):04d}"

    siglo = _SIGLO.match(crudo)
    if siglo:
        numero = int(siglo.group("ord"))
        return f"siglo {_romano(numero)}"

    decada = _DECADA.match(crudo)
    if decada and not _SOLO_ANIO.match(crudo):
        return f"años {decada.group('anio')}"

    iso = _parte_iso(crudo)
    if iso is not None:
        return iso
    return _vaga(crudo)


def formatear_fecha(valor: Any) -> str | None:
    """Texto `born`/`died` de PotterDB al formato uniforme del anuario.

    Devuelve `fecha · lugar (edad)` o None si la fuente no trae nada utilizable.
    """

    limpio = texto(valor)
    if limpio is None:
        return None
    limpio = unicodedata.normalize("NFC", limpio)
    limpio = limpio.replace("\ufffd", "-")
    limpio = _PRESUNTAMENTE.sub(" ", limpio)
    limpio = " ".join(limpio.split())

    edad: str | None = None
    encontrada = _EDAD.search(limpio)
    if encontrada:
        edad = encontrada.group("edad").strip()
        limpio = _EDAD.sub(" ", limpio)
        limpio = " ".join(limpio.split())
    edad_txt = _formatear_edad(edad) if edad else None

    # El primer separador entre la fecha y el lugar es la primera coma.
    if "," in limpio:
        cabecera, lugar = limpio.split(",", 1)
    else:
        cabecera, lugar = limpio, ""
    fecha = _fecha(cabecera)
    lugar_txt = " ".join(lugar.replace("\ufffd", "-").split()).strip(" ,;")

    partes = [parte for parte in (fecha, lugar_txt) if parte]
    resultado = " · ".join(partes)
    if edad_txt:
        resultado = f"{resultado} ({edad_txt})" if resultado else f"({edad_txt})"
    return resultado or None


def _formatear_edad(edad: str) -> str:
    """Edad de PotterDB en español: «at least 38» → «al menos 38 años»."""

    limpio = " ".join(edad.replace("–", "-").replace("—", "-").split()).casefold()
    limpio = re.sub(r"\bat least\b", "al menos", limpio)
    limpio = re.sub(r"\babout\b", "unos", limpio)
    limpio = re.sub(r"^(\d+)\s*$", r"\1 años", limpio)
    limpio = re.sub(r"^(.+)$", r"\1 años", limpio) if "años" not in limpio else limpio
    return limpio
