"""Limpieza compartida por la API, el CSV y el importador (contrato §4.2 y §4.3).

Una sola definición de qué es «texto válido» evita que el mismo dato entre limpio por
PotterDB y sucio por un POST o por el CSV: Unicode NFC, trim, los literales «null»/«none»
como NULL, listas sin vacíos ni duplicados, nombres sin signos raros ni números sueltos,
roles cerrados al anuario docente (alumnado y profesorado) y slugs con respaldo para que
«sin-slug» no se repita.
"""

from __future__ import annotations

import hashlib
import re
import unicodedata
from collections.abc import Mapping
from typing import Any, Final

#: Las cuatro casas de la tabla `casa`, indexadas por su forma sin mayúsculas.
CASAS: Final[dict[str, str]] = {
    casa.casefold(): casa for casa in ("Gryffindor", "Hufflepuff", "Ravenclaw", "Slytherin")
}

#: Dominio cerrado de `rol`: el anuario solo admite alumnado y profesorado.
ROLES: Final[tuple[str, ...]] = ("alumnado", "profesorado")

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
    "profesoras": "profesorado",
    "docente": "profesorado",
    "docentes": "profesorado",
    "teacher": "profesorado",
    "teachers": "profesorado",
    "maestro": "profesorado",
    "maestra": "profesorado",
    "maestros": "profesorado",
    "maestras": "profesorado",
    "staff": "profesorado",
    "professor": "profesorado",
    "professors": "profesorado",
    "headmaster": "profesorado",
    "headmistress": "profesorado",
    "matron": "profesorado",
    "librarian": "profesorado",
    "instructor": "profesorado",
}

#: Señales de plantilla de Hogwarts en `jobs` y `titles` (texto ya en minúsculas).
SENALES_PROFESORADO: Final[tuple[str, ...]] = (
    "teacher",
    "professor",
    "maestro",
    "maestra",
    "headmaster",
    "headmistress",
    "matron",
    "librarian",
    "instructor",
    "head of hogwarts",
    "hogwarts staff",
)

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
MAX_VARITAS: Final[int] = 1000

#: Tope de elementos por lista de la ficha: alias, familia y puestos.
MAX_ALIASES: Final[int] = 3
MAX_FAMILIA: Final[int] = 5
MAX_PUESTOS: Final[int] = 3

_ESPACIOS: Final[re.Pattern[str]] = re.compile(r"[ \t\r\f\v]+")
_SLUG: Final[re.Pattern[str]] = re.compile(r"[^a-z0-9]+")
_URL: Final[re.Pattern[str]] = re.compile(r"^https?://", re.IGNORECASE)
_CITA: Final[re.Pattern[str]] = re.compile(r"\s*\[\d+\]\s*")
_ENTRE_DIGITOS: Final[re.Pattern[str]] = re.compile(r"(?<=\d)\ufffd+(?=\d)")
_ANTES_PUNTUACION: Final[re.Pattern[str]] = re.compile(r"\s+([,;:.!?])")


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


def _arreglar_signos(limpio: str) -> str:
    """Repara la codificación rota y quita signos que no son parte de un nombre."""

    # PotterDB guarda «n�e» en lugar de «née» y «1992�1993» en lugar de un guion.
    arreglado = limpio.replace("n\ufffde", "née").replace("n\ufffd", "né")
    arreglado = _ENTRE_DIGITOS.sub("–", arreglado)
    arreglado = arreglado.replace("\ufffd", "'")
    arreglado = arreglado.replace("–", "-").replace("—", "-").replace("−", "-")
    arreglado = _CITA.sub(" ", arreglado)
    arreglado = re.sub(r"-{2,}", "-", arreglado)
    arreglado = _ESPACIOS.sub(" ", arreglado.replace("\n", " "))
    arreglado = _ANTES_PUNTUACION.sub(r"\1", arreglado)
    return arreglado.strip(" ,;")


def nombre(valor: Any) -> str | None:
    """Texto de una sola línea, sin signos raros, que además contiene alguna letra.

    Evita que `nombre` quede vacío, solo con espacios o compuesto de números y signos.
    Arregla la codificación rota, quita marcas de cita como «[1]», normaliza guiones y
    espacios; los nombres con cifras reales se conservan.
    """

    limpio = texto(valor)
    if limpio is None:
        return None
    limpio = _arreglar_signos(limpio)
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
    """Rol del anuario en su dominio cerrado: alumnado o profesorado.

    Acepta los sinónimos habituales (estudiante, alumno, profesor, docente, maestro…).
    Un valor desconocido no es un rol del anuario y devuelve None.
    """

    limpio = texto(valor)
    if limpio is None:
        return None
    return _SINONIMOS_ROL.get(limpio.casefold())


def rol_estricto(valor: Any) -> str | None:
    """Como `rol`, pero un texto con valor fuera del dominio lanza ValueError (400).

    Se usa en las escrituras de la API: un rol desconocido no se guarda como NULL en
    silencio. La cadena vacía sigue significando «quitar el rol».
    """

    limpio = texto(valor)
    if limpio is None:
        return None
    canonico = _SINONIMOS_ROL.get(limpio.casefold())
    if canonico is None:
        raise ValueError("rol debe ser alumnado o profesorado")
    return canonico


def variantes_rol(valor: str) -> list[str]:
    """Todas las formas con las que el almacén puede guardar un rol canónico.

    La columna `rol` es texto libre y las filas anteriores al dominio guardan valores
    como «Estudiante» o «Profesora»; el filtro tiene que encontrarlas sin reescribirlas.
    """

    canonico = _SINONIMOS_ROL.get(valor.casefold(), valor.casefold())
    return sorted(sinonimo for sinonimo, destino in _SINONIMOS_ROL.items() if destino == canonico)


def clasificar_rol(attributes: Mapping[str, Any]) -> str | None:
    """Rol de una ficha de PotterDB, o None si no es alumnado ni profesorado.

    Profesorado si alguna ocupación o título menciona la plantilla de Hogwarts (teacher,
    professor, maestro, headmaster, matron, librarian, instructor…). Alumnado si tiene
    casa. Lo demás (funcionarios, criaturas, objetos) no entra en el anuario.
    """

    puestos = [str(valor) for valor in attributes.get("jobs") or []]
    puestos += [str(valor) for valor in attributes.get("titles") or []]
    texto_puestos = " ".join(puestos).casefold()
    if any(
        re.search(rf"\b{re.escape(senal)}", texto_puestos) for senal in SENALES_PROFESORADO
    ):
        return "profesorado"
    casa = attributes.get("house")
    if isinstance(casa, str) and casa.strip():
        return "alumnado"
    return None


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
