"""Limpieza compartida por la API, el CSV y el importador (contrato §4.2 y §4.3).

Una sola definición de qué es «texto válido» evita que el mismo dato entre limpio por
PotterDB y sucio por un POST o por el CSV: Unicode NFC, trim, los literales «null»/«none»
como NULL, listas sin vacíos ni duplicados, nombres que no sean solo números o signos y
slugs con respaldo para que «sin-slug» no se repita.
"""

from __future__ import annotations

import hashlib
import re
import unicodedata
from typing import Any, Final

#: Las cuatro casas de la tabla `casa`, indexadas por su forma sin mayúsculas.
CASAS: Final[dict[str, str]] = {
    casa.casefold(): casa for casa in ("Gryffindor", "Hufflepuff", "Ravenclaw", "Slytherin")
}

#: Dominio cerrado de `rol`; el filtro del anuario usa exactamente estos valores.
ROLES: Final[tuple[str, ...]] = ("alumnado", "profesorado", "resto")

_SINONIMOS_ROL: Final[dict[str, str]] = {
    "alumnado": "alumnado",
    "alumno": "alumnado",
    "alumna": "alumnado",
    "alumnos": "alumnado",
    "alumnas": "alumnado",
    "estudiante": "alumnado",
    "estudiantes": "alumnado",
    "student": "alumnado",
    "students": "alumnado",
    "profesorado": "profesorado",
    "profesor": "profesorado",
    "profesora": "profesorado",
    "profesores": "profesorado",
    "docente": "profesorado",
    "docentes": "profesorado",
    "teacher": "profesorado",
    "staff": "profesorado",
    "professor": "profesorado",
    "resto": "resto",
    "otro": "resto",
    "otros": "resto",
    "other": "resto",
}

#: Textos que la fuente y los clientes usan para «no hay valor» y que NO son datos.
LITERALES_NULOS: Final[frozenset[str]] = frozenset(
    {"null", "none", "nil", "undefined", "n/a", "na", "nan", "-", "--", "sin datos"}
)

MAX_NOMBRE: Final[int] = 200
MAX_DESCRIPCION: Final[int] = 5000
MAX_ALIAS: Final[int] = 120
MAX_SLUG: Final[int] = 120
MAX_MADERA: Final[int] = 60
MAX_LUGAR: Final[int] = 100
MAX_ROL: Final[int] = 30
MAX_CASA: Final[int] = 20

#: Tope de elementos por lista de la ficha: alias, familia y puestos.
MAX_ALIASES: Final[int] = 3
MAX_FAMILIA: Final[int] = 5
MAX_PUESTOS: Final[int] = 3

_ESPACIOS: Final[re.Pattern[str]] = re.compile(r"[ \t\r\f\v]+")
_SLUG: Final[re.Pattern[str]] = re.compile(r"[^a-z0-9]+")
_URL: Final[re.Pattern[str]] = re.compile(r"^https?://", re.IGNORECASE)


def texto(valor: Any) -> str | None:
    """NFC y trim; vacío, no-texto y los literales «null»/«none» son NULL."""

    if not isinstance(valor, str):
        return None
    limpio = unicodedata.normalize("NFC", valor).strip()
    if not limpio or limpio.casefold() in LITERALES_NULOS:
        return None
    return limpio


def vivo_de(muerte: Any) -> bool | None:
    """Proyección única de §4.6: false si hay muerte; si no, desconocido.

    La usan el normalizador (respaldo cuando BaseX no está) y la capa XML. Nunca
    devuelve `True`: la ausencia de muerte no demuestra que el personaje esté vivo.
    """

    return False if texto(muerte) is not None else None


def nombre(valor: Any) -> str | None:
    """Texto de una sola línea que además contiene alguna letra.

    Evita que `nombre` quede vacío, solo con espacios o compuesto de números y signos,
    que es lo que dejaba pasar la limpieza anterior.
    """

    limpio = texto(valor)
    if limpio is None:
        return None
    limpio = _ESPACIOS.sub(" ", limpio.replace("\n", " ")).strip()
    if not limpio or not any(caracter.isalpha() for caracter in limpio):
        return None
    return limpio


def lista(valor: Any) -> list[str]:
    """Lista limpia, sin vacíos ni duplicados, conservando el orden de entrada."""

    if not isinstance(valor, list | tuple | set):
        return []
    vistos: dict[str, str] = {}
    for elemento in valor:
        limpio = texto(elemento)
        if limpio is None:
            continue
        vistos.setdefault(limpio.casefold(), limpio[:MAX_ALIAS].strip())
    return list(vistos.values())


def limitar(valores: list[str], maximo: int) -> list[str]:
    """Se queda con los primeros `maximo` elementos: el orden de la fuente manda.

    La lista ya viene limpia y sin duplicados; lo que no cabe no se publica en la
    ficha ni se guarda en el documento XML.
    """

    return valores[:maximo]


def rol(valor: Any) -> str | None:
    """Rol del anuario en su dominio cerrado: alumnado, profesorado o resto."""

    limpio = texto(valor)
    if limpio is None:
        return None
    return _SINONIMOS_ROL.get(limpio.casefold(), "resto")


def variantes_rol(valor: str) -> list[str]:
    """Todas las formas con las que el almacén puede guardar un rol canónico.

    La columna `rol` es texto libre y las filas anteriores al dominio guardan valores
    como «Estudiante» o «Profesora»; el filtro tiene que encontrarlas sin reescribirlas.
    """

    canonico = _SINONIMOS_ROL.get(valor.casefold(), valor.casefold())
    return sorted(sinonimo for sinonimo, destino in _SINONIMOS_ROL.items() if destino == canonico)


def url_imagen(valor: Any) -> str | None:
    """URL http(s) de un retrato; cualquier otra cosa es NULL."""

    limpio = texto(valor)
    if limpio is None or not _URL.match(limpio):
        return None
    return limpio


def slug(valor: Any, respaldo: Any = None) -> str:
    """Slug en minúsculas; si no queda nada, uno estable a partir del respaldo.

    El respaldo (normalmente el `potterdb_id`) evita que dos fichas sin slug compartan
    el mismo «sin-slug»: cada una recibe `personaje-<8 hex>`, así que nunca hay colisión.
    """

    limpio = texto(valor)
    semilla = limpio if limpio is not None else (texto(respaldo) or "")
    sin_acentos = (
        unicodedata.normalize("NFKD", semilla).encode("ascii", "ignore").decode("ascii").lower()
    )
    generado = _SLUG.sub("-", sin_acentos).strip("-")[:MAX_SLUG].strip("-")
    if generado:
        return generado
    digest = hashlib.sha256((semilla or "sin-slug").encode("utf-8")).hexdigest()[:8]
    return f"personaje-{digest}"


def cabecera_csv(valor: str) -> str:
    """Nombre de columna del CSV sin BOM ni espacios de más."""

    return valor.strip().lstrip("\ufeff").strip()
