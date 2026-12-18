"""Normalizador de personajes de PotterDB (contrato §4.2, issue #8).

Aplica las reglas de limpieza de la fuente con el módulo compartido `limpieza`: NFC, trim,
nulos y el texto «null» como NULL, alias sin vacíos ni duplicados, nombres que no sean
solo números, casa del catálogo, varita desde `attributes.wands` y `vivo` derivado de
`died` con la misma función que la capa XML. El slug nunca colisiona: si la fuente no
trae uno utilizable se deriva del `potterdb_id`, y dos fichas distintas de la misma
pasada reciben sufijos `-2`, `-3`…
"""

import hashlib
import json
import logging
import re
from collections.abc import Mapping
from typing import Any, Final

from app.core.limpieza import (
    CASAS,
    MAX_ALIASES,
    MAX_MADERA,
    MAX_NOMBRE,
    clasificar_rol,
    limitar,
    url_imagen,
    vivo_de,
)
from app.core.limpieza import (
    lista as limpiar_lista,
)
from app.core.limpieza import (
    nombre as limpiar_nombre,
)
from app.core.limpieza import (
    slug as limpiar_slug,
)
from app.core.limpieza import (
    texto as limpiar_texto,
)
from app.models.personaje import FichaFuente, Varita
from app.repositories.postgres import CAMPOS_FUENTE

logger = logging.getLogger("anuario.importacion")

#: Las cuatro casas de la tabla `casa`; una casa desconocida descarta el personaje.
CASAS_FUENTE: Final[dict[str, str]] = CASAS


def _numero(valor: Any) -> float | None:
    """Longitud de varita: admite número y texto con coma o punto decimal."""

    if isinstance(valor, bool) or valor is None:
        return None
    if isinstance(valor, int | float):
        return float(valor)
    if isinstance(valor, str):
        try:
            return float(valor.strip().replace(",", "."))
        except ValueError:
            return None
    return None


def _texto_corto(valor: Any) -> str | None:
    """Texto de la fuente recortado a la longitud real de la columna `varchar(60)`."""

    limpio = limpiar_texto(valor)
    return None if limpio is None else limpio[:MAX_MADERA].strip() or None


#: Fracciones de pulgada que PotterDB escribe en `wands` («10¾'»).
_FRACCIONES: Final[dict[str, float]] = {"¼": 0.25, "½": 0.5, "¾": 0.75}

_LONGITUD_PULGADAS: Final[re.Pattern[str]] = re.compile(
    r"(?P<entero>\d+)(?:[.,](?P<decimal>\d+))?\s*(?P<fraccion>[¼½¾])?"
)

#: Maderas conocidas; se buscan de la más larga a la más corta para no cortar «English oak».
_MADERAS: Final[tuple[str, ...]] = (
    "english oak",
    "black walnut",
    "sugar maple",
    "silver lime",
    "blackthorn",
    "hawthorn",
    "hornbeam",
    "rosewood",
    "redwood",
    "driftwood",
    "sycamore",
    "chestnut",
    "dogwood",
    "juniper",
    "sequoia",
    "snakewood",
    "acacia",
    "walnut",
    "willow",
    "cherry",
    "cedar",
    "cypress",
    "poplar",
    "rowan",
    "alder",
    "maple",
    "holly",
    "elder",
    "yew",
    "ash",
    "oak",
    "birch",
    "elm",
    "fir",
    "pine",
    "spruce",
    "beech",
    "aspen",
    "bamboo",
    "hazel",
    "olive",
    "pear",
    "apple",
    "vine",
)

#: Núcleos conocidos; las frases largas van primero.
_NUCLEOS: Final[tuple[str, ...]] = (
    "white river monster spine",
    "snallygaster heartstring",
    "horned serpent horn",
    "thunderbird tail feather",
    "thestral tail hair",
    "unicorn tail hair",
    "dragon heartstring",
    "phoenix feather",
    "wampus cat hair",
    "jackalope antler",
    "dittany stalk",
    "kneazle whisker",
    "troll whisker",
    "mermaid hair",
    "kelpie hair",
    "unicorn hair",
    "thestral hair",
    "veela hair",
    "coral",
    "shell",
    "bone",
)

#: Nombre en español de cada madera y cada núcleo para el campo de texto `varitas`.
_MADERAS_ES: Final[dict[str, str]] = {
    "english oak": "roble inglés",
    "black walnut": "nogal negro",
    "sugar maple": "arce azucarero",
    "silver lime": "tilo plateado",
    "blackthorn": "endrino",
    "hawthorn": "espino",
    "hornbeam": "carpe",
    "rosewood": "palosanto",
    "redwood": "secuoya roja",
    "driftwood": "madera a la deriva",
    "sycamore": "sicomoro",
    "chestnut": "castaño",
    "dogwood": "cornejo",
    "juniper": "enebro",
    "sequoia": "secuoya",
    "snakewood": "madera de serpiente",
    "acacia": "acacia",
    "walnut": "nogal",
    "willow": "sauce",
    "cherry": "cerezo",
    "cedar": "cedro",
    "cypress": "ciprés",
    "poplar": "álamo",
    "rowan": "serbal",
    "alder": "aliso",
    "maple": "arce",
    "holly": "acebo",
    "elder": "saúco",
    "yew": "tejo",
    "ash": "fresno",
    "oak": "roble",
    "birch": "abedul",
    "elm": "olmo",
    "fir": "abeto",
    "pine": "pino",
    "spruce": "pícea",
    "beech": "haya",
    "aspen": "álamo temblón",
    "bamboo": "bambú",
    "hazel": "avellano",
    "olive": "olivo",
    "pear": "peral",
    "apple": "manzano",
    "vine": "vid",
}

_NUCLEOS_ES: Final[dict[str, str]] = {
    "white river monster spine": "espina de monstruo del río Blanco",
    "snallygaster heartstring": "cuerda de corazón de snallygaster",
    "horned serpent horn": "cuerno de serpiente cornuda",
    "thunderbird tail feather": "pluma de cola de pájaro trueno",
    "thestral tail hair": "pelo de cola de testral",
    "unicorn tail hair": "pelo de cola de unicornio",
    "dragon heartstring": "cuerda de corazón de dragón",
    "phoenix feather": "pluma de fénix",
    "wampus cat hair": "pelo de gato wampus",
    "jackalope antler": "asta de jackalope",
    "dittany stalk": "tallo de dictamo",
    "kneazle whisker": "bigote de kneazle",
    "troll whisker": "bigote de trol",
    "mermaid hair": "pelo de sirena",
    "kelpie hair": "pelo de kelpie",
    "unicorn hair": "pelo de unicornio",
    "thestral hair": "pelo de testral",
    "veela hair": "pelo de veela",
    "coral": "coral",
    "shell": "concha",
    "bone": "hueso",
}

#: Palabras que identifican un núcleo cuando la fuente no usa una frase conocida.
_MATERIALES_NUCLEO: Final[re.Pattern[str]] = re.compile(
    r"\b(feather|hair|heartstring|whisker|horn|spine|scale|tail)\b", re.IGNORECASE
)

#: Una varita temporal o dudosa pierde ante una definitiva con los mismos datos.
_TEMPORAL: Final[re.Pattern[str]] = re.compile(r"temporar|former|possib|looks like", re.IGNORECASE)


def _longitud_cm(texto: str) -> float | None:
    """Pulgada de `wands` → cm; «Unknown length» no es una longitud.

    PotterDB escribe la medida en pulgadas con «'»: 11' son 27,9 cm. Si el texto
    declara «cm», se respeta el valor tal cual.
    """

    if "length" in texto.casefold():
        return None
    encontrado = _LONGITUD_PULGADAS.search(texto)
    if encontrado is None:
        return None
    valor = float(encontrado.group("entero"))
    if encontrado.group("decimal"):
        valor += float(f"0.{encontrado.group('decimal')}")
    valor += _FRACCIONES.get(encontrado.group("fraccion") or "", 0.0)
    if re.search(r"\bcm\b", texto, re.IGNORECASE):
        return round(valor, 1)
    return round(valor * 2.54, 1)


def _longitud_legacy(valor: Any) -> float | None:
    """Longitud del `wand` antiguo: número o texto; con «'» se convierte a cm."""

    if isinstance(valor, bool) or valor is None:
        return None
    if isinstance(valor, int | float):
        return float(valor)
    if isinstance(valor, str):
        if re.search(r"['\"′’¼½¾]", valor):
            return _longitud_cm(valor)
        return _numero(valor)
    return None


def _encontrar(texto: str, opciones: tuple[str, ...]) -> str | None:
    """Primera opción conocida que aparece como palabra completa."""

    for opcion in sorted(opciones, key=len, reverse=True):
        encontrado = re.search(rf"\b{re.escape(opcion)}\b", texto, re.IGNORECASE)
        if encontrado:
            return encontrado.group(0)
    return None


def _es_parte_nucleo(parte: str) -> bool:
    """La parte describe el núcleo (aunque sea desconocido) y no la madera."""

    bajo = parte.casefold()
    if "unknown" in bajo:
        return False
    return "core" in bajo or _encontrar(parte, _NUCLEOS) is not None


def _madera(partes: list[str]) -> str | None:
    """Madera: una palabra conocida en una parte que no sea longitud ni núcleo."""

    for parte in partes:
        if _longitud_cm(parte) is not None or _es_parte_nucleo(parte):
            continue
        encontrada = _encontrar(parte, _MADERAS)
        if encontrado := encontrada:
            return encontrado
    return None


def _nucleo(partes: list[str]) -> str | None:
    """Núcleo: frase conocida o material junto a la palabra «core»."""

    for parte in partes:
        if "unknown" in parte.casefold():
            continue
        encontrado = _encontrar(parte, _NUCLEOS)
        if encontrado:
            return encontrado
        if "core" in parte.casefold() and _MATERIALES_NUCLEO.search(parte):
            candidato = re.sub(r"\bcore\b.*$", "", parte, flags=re.IGNORECASE).strip(" ,")
            if candidato and "wood" not in candidato.casefold():
                return candidato
    return None


def _varita_desde_texto(texto: str) -> Varita | None:
    """Un texto de `wands` → compuesto; None si no hay ningún dato utilizable."""

    limpio = limpiar_texto(texto)
    if limpio is None:
        return None
    partes = [parte.strip() for parte in limpio.split(",") if parte.strip()]
    longitud = next(
        (medida for parte in partes if (medida := _longitud_cm(parte)) is not None),
        None,
    )
    varita = Varita(
        madera=_texto_corto(_madera(partes)),
        nucleo=_texto_corto(_nucleo(partes)),
        longitud_cm=longitud,
    )
    return None if varita == Varita() else varita


def _varita_desde_mapa(datos: Mapping[str, Any]) -> Varita | None:
    """Compatibilidad con el `attributes.wand` que describía el contrato §4.2."""

    varita = Varita(
        madera=_texto_corto(datos.get("wood")),
        nucleo=_texto_corto(datos.get("core")),
        longitud_cm=_longitud_legacy(datos.get("length")),
    )
    return None if varita == Varita() else varita


def _varita(attributes: Mapping[str, Any]) -> Varita | None:
    """`attributes.wands` (lista de textos) → `varita`; admite el `wand` antiguo.

    PotterDB devuelve una lista de frases como «11', Holly, phoenix feather». Se elige
    la varita con más datos y, a igualdad, la que no es temporal ni dudosa.
    """

    candidatos: list[tuple[Varita, bool]] = []
    wands = attributes.get("wands")
    if isinstance(wands, str):
        wands = [wands]
    if isinstance(wands, list):
        for elemento in wands:
            if isinstance(elemento, Mapping):
                varita = _varita_desde_mapa(elemento)
                temporal = False
            elif isinstance(elemento, str):
                varita = _varita_desde_texto(elemento)
                temporal = bool(_TEMPORAL.search(elemento))
            else:
                continue
            if varita is not None:
                candidatos.append((varita, temporal))
    antigua = attributes.get("wand")
    if isinstance(antigua, Mapping):
        varita = _varita_desde_mapa(antigua)
        if varita is not None:
            candidatos.append((varita, False))
    if not candidatos:
        return None

    def _puntos(candidato: tuple[Varita, bool]) -> tuple[int, bool]:
        """Puntúa una varita por sus datos conocidos y prefiere la definitiva."""
        varita, temporal = candidato
        datos = sum(
            valor is not None for valor in (varita.madera, varita.nucleo, varita.longitud_cm)
        )
        return datos, not temporal

    return max(candidatos, key=_puntos)[0]


def _traducir(valor: str | None, mapa: dict[str, str]) -> str | None:
    """Madera o núcleo en español; lo desconocido se conserva tal cual."""

    if valor is None:
        return None
    return mapa.get(valor.casefold(), valor)


def _varitas_de(attributes: Mapping[str, Any]) -> list[Varita]:
    """Todas las varitas utilizables de `attributes.wands` (y del `wand` antiguo)."""

    varitas: list[Varita] = []
    vistos: set[tuple[str | None, str | None, float | None]] = set()

    def _anadir(varita: Varita | None) -> None:
        """Añade la varita si tiene datos y no está repetida."""
        if varita is None or varita == Varita():
            return
        clave = (varita.madera, varita.nucleo, varita.longitud_cm)
        if clave in vistos:
            return
        vistos.add(clave)
        varitas.append(varita)

    wands = attributes.get("wands")
    if isinstance(wands, str):
        wands = [wands]
    if isinstance(wands, list):
        for elemento in wands:
            if isinstance(elemento, Mapping):
                _anadir(_varita_desde_mapa(elemento))
            elif isinstance(elemento, str):
                _anadir(_varita_desde_texto(elemento))
    antigua = attributes.get("wand")
    if isinstance(antigua, Mapping):
        _anadir(_varita_desde_mapa(antigua))
    return varitas


def _formato_varita(varita: Varita) -> str | None:
    """Una varita legible en español: «Acebo, pluma de fénix, 27,9 cm»."""

    partes: list[str] = []
    madera = _traducir(varita.madera, _MADERAS_ES)
    nucleo = _traducir(varita.nucleo, _NUCLEOS_ES)
    if madera:
        partes.append(madera[:1].upper() + madera[1:])
    if nucleo:
        partes.append(nucleo)
    if varita.longitud_cm is not None:
        medida = f"{varita.longitud_cm:.1f}".rstrip("0").rstrip(".").replace(".", ",")
        partes.append(f"{medida} cm")
    return ", ".join(partes) or None


def _texto_varitas(varitas: list[Varita]) -> str | None:
    """Campo de texto `varitas`: todas las varitas, separadas por «; «."""

    textos = [texto for varita in varitas if (texto := _formato_varita(varita))]
    return "; ".join(textos) or None


def _huella(ficha: FichaFuente) -> str:
    """row_hash de §4.2.1: solo los campos de fuente, para que repetir dé 0 altas."""

    contenido = ficha.model_dump(mode="json", include=set(CAMPOS_FUENTE))
    serializado = json.dumps(contenido, ensure_ascii=False, sort_keys=True)
    return hashlib.sha256(serializado.encode("utf-8")).hexdigest()


class Normalizador:
    """Recurso `character` de PotterDB (JSON:API) → `FichaFuente` de PostgreSQL."""

    def __init__(self) -> None:
        """Prepara el registro de slugs usados en esta pasada."""
        #: Slugs ya emitidos en esta pasada, para que no choquen entre sí.
        self._slugs: dict[str, str] = {}

    def _slug_unico(self, base: str, potterdb_id: str) -> str:
        """Slug libre: el mismo personaje conserva el suyo y otro recibe un sufijo."""

        propietario = self._slugs.get(base)
        if propietario is None or propietario == potterdb_id:
            self._slugs[base] = potterdb_id
            return base
        numero = 2
        while True:
            candidato = f"{base[:114]}-{numero}"
            dueño = self._slugs.get(candidato)
            if dueño is None or dueño == potterdb_id:
                self._slugs[candidato] = potterdb_id
                return candidato
            numero += 1

    def ficha(self, recurso: Mapping[str, Any]) -> FichaFuente | None:
        """Devuelve la ficha lista para el upsert, o None si el recurso se descarta.

        Se descarta lo que la tabla no puede guardar: sin `potterdb_id`, sin un nombre con
        letras, con un nombre que no cabe en el modelo o con una casa fuera del catálogo.
        """

        attributes = recurso.get("attributes")
        if not isinstance(attributes, Mapping):
            return None
        potterdb_id = limpiar_texto(recurso.get("id"))
        nombre = limpiar_nombre(attributes.get("name"))
        if potterdb_id is None or nombre is None or len(nombre) > MAX_NOMBRE:
            logger.debug("ficha_descartada", extra={"potterdb_id": potterdb_id, "motivo": "nombre"})
            return None

        rol = clasificar_rol(attributes)
        if rol is None:
            logger.debug("ficha_descartada", extra={"potterdb_id": potterdb_id, "motivo": "rol"})
            return None

        casa = None
        casa_fuente = limpiar_texto(attributes.get("house"))
        if casa_fuente is not None:
            casa = CASAS.get(casa_fuente.casefold())
            if casa is None:
                logger.debug(
                    "ficha_descartada",
                    extra={"potterdb_id": potterdb_id, "motivo": f"casa {casa_fuente}"},
                )
                return None

        original = attributes.get("name")
        # Orden del slug: el de la fuente, si no el nombre, y si no el potterdb_id.
        base = limpiar_slug(attributes.get("slug") or nombre, respaldo=potterdb_id)
        ficha = FichaFuente(
            potterdb_id=potterdb_id,
            slug=self._slug_unico(base, potterdb_id),
            nombre=nombre,
            row_hash="",
            nombre_original=original if isinstance(original, str) else None,
            especie=limpiar_texto(attributes.get("species")),
            genero=limpiar_texto(attributes.get("gender")),
            casa=casa,
            patronus=limpiar_texto(attributes.get("patronus")),
            vivo=vivo_de(attributes.get("died")),
            rol=rol,
            alias=limitar(limpiar_lista(attributes.get("alias_names")), MAX_ALIASES),
            varita=_varita(attributes),
            varitas=_texto_varitas(_varitas_de(attributes)),
            retrato_url=url_imagen(attributes.get("image")),
        )
        return ficha.model_copy(update={"row_hash": _huella(ficha)})
