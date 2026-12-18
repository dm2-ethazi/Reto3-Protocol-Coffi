"""ServicioXml: ficha documental en BaseX y carga de la narrativa (contrato §4.4, #12).

La narrativa son los campos que PostgreSQL no guarda: nacimiento, muerte, familia,
puestos y títulos (de PotterDB) y la reseña (siempre local). Cargarla aplica la regla
de §4.2.2 en el almacén dueño: se sustituye cada campo de fuente salvo el que tenga
`editado="true"` en control, y se conservan siempre la reseña y el control.
"""

import hashlib
import json
import logging
from collections.abc import Callable, Iterator, Mapping
from datetime import UTC, datetime
from typing import Any, Final, Protocol

from app.core.defensas import json_profundo
from app.core.errors import (
    CharacterNotFoundError,
    QueryNotAllowedError,
    SlugAlreadyExistsError,
    ValidationFailedError,
    XmlFieldReadOnlyError,
)
from app.core.fechas import formatear_fecha
from app.core.limpieza import MAX_FAMILIA, MAX_PUESTOS, clasificar_rol, vivo_de
from app.core.limpieza import nombre as limpiar_nombre
from app.models.documento import (
    CAMPOS_DOCUMENTALES,
    CAMPOS_FUENTE_XML,
    CAMPOS_SOLO_LECTURA_XML,
    AltaDocumental,
    CampoControl,
    ClaveDocumento,
    ConsultaXml,
    DocumentoPersonaje,
    EdicionDocumental,
    FichaNarrativa,
    IdConsulta,
    ResultadoConsulta,
    ResultadoNarrativa,
    VistaDocumento,
)
from app.models.personaje import CampoEditado, Personaje
from app.models.trace import LayerTrace
from app.repositories.anr1 import TipoEntrada
from app.repositories.basex import RepositorioBaseX
from app.repositories.xml_documento import (
    COLECCION_SIN_CASA,
    PATRON_SLUG,
    a_xml,
    coleccion_de,
    desde_xml,
    limpiar_lista,
    limpiar_texto,
    ruta_documento,
)
from app.services.snapshots import EntradaFuente

logger = logging.getLogger("anuario.xml")


# Catálogo de §4.4: parámetros obligatorios de cada consulta. No se admite ninguno más.
CATALOGO: Final[dict[str, tuple[str, tuple[str, ...]]]] = {
    "Q1": ("Personajes de una casa", ("casa",)),
    "Q2": ("Búsqueda por nombre o alias", ("texto",)),
    "Q3": ("Recuento por casa", ()),
    "Q4": ("Modificación persistente de un campo documental", ("slug", "campo", "valor")),
    "Q5": ("Validación del documento con anuario.xsd en el servidor", ("slug",)),
    "Q6": ("Borrado del documento y comprobación", ("slug",)),
}

_LISTAS: Final[frozenset[str]] = frozenset({"familia", "puestos", "titulos"})

#: Tope de elementos de cada lista: la ficha no publica más y el XML no crece sin fin.
_LIMITES_LISTA: Final[dict[str, int]] = {"familia": MAX_FAMILIA, "puestos": MAX_PUESTOS}


class ProyeccionVivo(Protocol):
    """Quien guarda `vivo` (PostgreSQL): la escritura XML solo recalcula esa columna."""

    def actualizar_vivo(self, slug: str, vivo: bool | None) -> bool:
        """Recalcula la columna `vivo` de la fila; devuelve si existía."""
        ...


def _slug(valor: str) -> str:
    """Slug limpio y validado: es la única entrada que llega a una ruta de BaseX."""

    slug = valor.strip()
    if not PATRON_SLUG.fullmatch(slug) or len(slug) > 120:
        raise ValidationFailedError(f"Slug no válido: {valor!r}")
    return slug


def _valor_campo(campo: str, valor: Any) -> str | list[str] | None:
    """Limpia un campo documental como la importación (§4.2): NFC, trim, sin vacíos."""

    if campo in _LISTAS:
        limpia = limpiar_lista(valor)
        tope = _LIMITES_LISTA.get(campo)
        return limpia[:tope] if tope is not None else limpia
    if campo == "resena":
        if valor is None:
            return None
        texto = str(valor).strip()
        return texto or None
    return limpiar_texto(valor)


def _lista_de_variable(texto: str) -> list[str]:
    """Q4 recibe texto: una lista va como array JSON o separada por «|»."""

    crudo = texto.strip()
    if crudo.startswith("["):
        try:
            if json_profundo(crudo.encode()):
                raise ValidationFailedError("valor supera la profundidad máxima")
            datos: list[Any] = json.loads(crudo)
        except (ValueError, RecursionError) as exc:
            raise ValidationFailedError("valor no es un array JSON válido") from exc
        return limpiar_lista([str(x) for x in datos if x is not None])
    return limpiar_lista(crudo.split("|")) if crudo else []


def _campos_enviados(cuerpo: EdicionDocumental, *, ignorar: tuple[str, ...] = ()) -> list[str]:
    """Campos documentales presentes en el cuerpo; rechaza cualquier otra clave."""

    extra = set(cuerpo.model_extra or {})
    solo_lectura = sorted(extra & CAMPOS_SOLO_LECTURA_XML)
    if solo_lectura:
        raise XmlFieldReadOnlyError(
            f"Campos de solo lectura en la capa XML: {', '.join(solo_lectura)}. "
            "La identidad y la casa se cambian en /characters."
        )
    if extra:
        raise ValidationFailedError(f"Campos desconocidos: {', '.join(sorted(extra))}")
    return [c for c in CAMPOS_DOCUMENTALES if c in cuerpo.model_fields_set and c not in ignorar]


def _marcar(
    control: list[CampoControl], campos: list[str], momento: datetime
) -> list[CampoControl]:
    """Añade o renueva la marca de los campos de fuente editados; la reseña no se marca."""

    fuente = [c for c in campos if c in CAMPOS_FUENTE_XML]
    conservadas = [m for m in control if m.nombre not in fuente]
    nuevas = [
        CampoControl.model_validate({"nombre": c, "editado": True, "actualizado_en": momento})
        for c in fuente
    ]
    return conservadas + nuevas


def _contenido(documento: DocumentoPersonaje) -> dict[str, Any]:
    """Lo que cuenta como cambio: todo salvo import-id y la fecha de actualización."""

    return documento.model_dump(exclude={"import_id", "actualizado_en"})


class ServicioXml:
    """Orquesta el repositorio de BaseX; no conoce HTTP ni XQuery."""

    def __init__(self, repositorio: RepositorioBaseX) -> None:
        """Recibe el repositorio: el servicio no abre conexiones ni transacciones."""

        self._repo = repositorio

    def disponible(self) -> bool:
        """BaseX responde a una consulta trivial con las credenciales configuradas."""

        return self._repo.disponible()

    def documento(self, slug: str) -> tuple[str, DocumentoPersonaje]:
        """(colección, documento) del slug o CHARACTER_NOT_FOUND."""

        encontrado = self._repo.buscar(slug)
        if encontrado is None:
            raise CharacterNotFoundError(f"No hay ficha documental para '{slug}'")
        ruta, xml = encontrado
        return ruta.split("/", 1)[0], desde_xml(xml)

    def abrir(self, slug: str) -> tuple[str, DocumentoPersonaje] | None:
        """(ruta, documento) del slug, o None si no tiene ficha documental."""

        encontrado = self._repo.buscar(slug)
        if encontrado is None:
            return None
        ruta, xml = encontrado
        return ruta, desde_xml(xml)

    def copiar_claves(
        self, slug: str, *, nombre: str, alias: list[str], casa: str | None, mover: bool
    ) -> bool:
        """Lleva al documento el nombre y los alias de PostgreSQL y, si toca, lo mueve.

        Son claves copiadas (§4.4): no llevan marca y `control` no se toca. Devuelve
        False si no hay ficha documental.
        """

        abierto = self.abrir(slug)
        if abierto is None:
            return False
        self.restaurar(*abierto, {}, nombre=nombre, alias=alias, casa=casa, mover=mover)
        return True

    def marcas(self, slug: str) -> list[CampoEditado]:
        """Campos documentales marcados en `control`, para el distintivo «editado»."""

        abierto = self.abrir(slug)
        if abierto is None:
            return []
        return [
            CampoEditado(campo=m.nombre, actualizado_en=m.actualizado_en)
            for m in abierto[1].control
            if m.editado
        ]

    def restaurar(
        self,
        ruta: str,
        documento: DocumentoPersonaje,
        valores: Mapping[str, Any],
        *,
        nombre: str,
        alias: list[str],
        casa: str | None,
        mover: bool,
        ahora: datetime | None = None,
    ) -> None:
        """Escribe los valores de fuente, retira sus marcas y, si toca, mueve el documento.

        `nombre` y `alias` son las copias de la fila de PostgreSQL.

        Es una única actualización de BaseX: se aplica entera o no se aplica (§4.2.2).
        """

        datos = documento.model_dump()
        datos.update(valores)
        datos["nombre"] = limpiar_texto(nombre) or documento.slug
        datos["alias"] = limpiar_lista(alias)
        datos["control"] = [m.model_dump() for m in documento.control if m.nombre not in valores]
        datos["actualizado_en"] = ahora or datetime.now(UTC)
        destino = ruta_documento(coleccion_de(casa), documento.slug) if mover else ruta
        self._repo.guardar(destino, a_xml(DocumentoPersonaje.model_validate(datos)), ruta)
        logger.info("xml_reescrito", extra={"slug": documento.slug, "campos": list(valores)})

    def borrar(self, slug: str) -> int:
        """Retira el documento del slug, en la colección en la que esté (§3, DELETE)."""

        return self._repo.borrar(slug)

    def mover(self, slug: str, casa: str | None) -> bool:
        """Mueve el documento a la colección de su casa nueva (§4.4, db:rename).

        La casa es la ruta del documento, así que cambiarla desde el CRUD no reescribe la
        ficha: se traslada tal cual a `anuario/<casa>/<slug>.xml`. Devuelve False si no
        había documento (el CRUD no crea fichas documentales) o si ya estaba en su sitio.
        """

        encontrado = self._repo.buscar(slug)
        if encontrado is None:
            return False
        ruta, xml = encontrado
        destino = ruta_documento(coleccion_de(casa), slug)
        if destino == ruta:
            return False
        self._repo.guardar(destino, xml, ruta)
        logger.info("xml_movido", extra={"slug": slug, "desde": ruta, "hasta": destino})
        return True

    def cargar_narrativa(
        self, ficha: FichaNarrativa, ahora: datetime | None = None
    ) -> ResultadoNarrativa:
        """Crea o regenera el documento del personaje respetando marcas y reseña."""

        momento = ahora or datetime.now(UTC)
        coleccion = coleccion_de(ficha.casa)
        ruta = ruta_documento(coleccion, ficha.slug)
        existente = self._repo.buscar(ficha.slug)
        anterior_ruta = existente[0] if existente else None
        anterior = desde_xml(existente[1]) if existente else None

        conservados: list[str] = []
        valores: dict[str, Any] = {}
        editados = anterior.editados() if anterior else set()
        for campo in CAMPOS_FUENTE_XML:
            fuente = getattr(ficha, campo)
            if anterior is not None and campo in editados:
                local = getattr(anterior, campo)
                valores[campo] = local
                if local != fuente:
                    conservados.append(campo)
            else:
                valores[campo] = fuente

        nuevo = DocumentoPersonaje(
            slug=ficha.slug,
            potterdb_id=ficha.potterdb_id,
            import_id=ficha.import_id,
            actualizado_en=momento,
            nombre=ficha.nombre,
            alias=ficha.alias,
            resena=anterior.resena if anterior else None,
            control=anterior.control if anterior else [],
            **valores,
        )
        movido = anterior_ruta is not None and anterior_ruta != ruta
        if anterior is not None and not movido and _contenido(anterior) == _contenido(nuevo):
            accion = "sin_cambios"
        else:
            if anterior is not None and _contenido(anterior) == _contenido(nuevo):
                # Solo cambia la colección: se conserva la huella de la última importación.
                nuevo = nuevo.model_copy(
                    update={"import_id": anterior.import_id, "actualizado_en": momento}
                )
            self._repo.guardar(ruta, a_xml(nuevo), anterior_ruta)
            accion = "alta" if anterior is None else "actualizacion"

        resultado = ResultadoNarrativa(
            slug=ficha.slug,
            accion=accion,
            coleccion=coleccion,
            movido_desde=anterior_ruta.split("/", 1)[0] if movido and anterior_ruta else None,
            conservados_por_edicion=conservados,
            vivo=vivo_de(nuevo.muerte),
        )
        logger.info(
            "xml_narrativa",
            extra={
                "slug": ficha.slug,
                "accion": accion,
                "coleccion": coleccion,
                "conservados": conservados,
            },
        )
        return resultado

    # --- /sources/xml (#13) ------------------------------------------------------------

    def claves(self) -> list[ClaveDocumento]:
        """(slug, colección, potterdb_id) de cada documento: el listado de la capa."""

        return self._repo.claves()

    def crudo(self, slug: str) -> tuple[str, str]:
        """(ruta, xml) tal y como está guardado en BaseX, o CHARACTER_NOT_FOUND."""

        encontrado = self._repo.buscar(_slug(slug))
        if encontrado is None:
            raise CharacterNotFoundError(f"No hay ficha documental para '{slug}'")
        return encontrado

    def crear(
        self,
        alta: AltaDocumental,
        identidad: Personaje,
        proyeccion: ProyeccionVivo | None = None,
        ahora: datetime | None = None,
    ) -> VistaDocumento:
        """POST: crea la ficha de un personaje vivo que aún no la tiene.

        Nombre, alias, casa y potterdb_id se copian de la fila de PostgreSQL; los campos
        documentales que llegan son de una persona, así que los de fuente quedan marcados.
        """

        campos = _campos_enviados(alta)
        if self._repo.buscar(alta.slug) is not None:
            raise SlugAlreadyExistsError(f"'{alta.slug}' ya tiene ficha documental")
        momento = ahora or datetime.now(UTC)
        valores = {c: _valor_campo(c, getattr(alta, c)) for c in campos}
        documento = DocumentoPersonaje(
            slug=alta.slug,
            potterdb_id=identidad.potterdb_id,
            actualizado_en=momento,
            nombre=limpiar_texto(identidad.nombre) or alta.slug,
            alias=limpiar_lista(identidad.alias),
            control=_marcar([], [c for c in campos if valores[c] not in (None, [])], momento),
            **{c: v for c, v in valores.items() if v is not None},
        )
        ruta = ruta_documento(coleccion_de(identidad.casa), alta.slug)
        vivo = vivo_de(documento.muerte)
        if proyeccion is not None:
            # El XML es la verdad: sin muerte, la proyección vuelve a «sin muerte registrada».
            proyeccion.actualizar_vivo(alta.slug, vivo)
        self._repo.guardar(ruta, a_xml(documento))
        logger.info("xml_creado", extra={"slug": alta.slug, "campos": campos})
        return self._releer(alta.slug, vivo)

    def editar(
        self,
        slug: str,
        edicion: EdicionDocumental,
        proyeccion: ProyeccionVivo | None = None,
        ahora: datetime | None = None,
    ) -> VistaDocumento:
        """PUT: escribe los campos enviados y su marca en una sola actualización (§4.2.2)."""

        campos = _campos_enviados(edicion)
        if not campos:
            raise ValidationFailedError("No hay ningún campo documental que escribir")
        ruta, xml = self.crudo(slug)
        anterior = desde_xml(xml)
        momento = ahora or datetime.now(UTC)
        cambios: dict[str, Any] = {c: _valor_campo(c, getattr(edicion, c)) for c in campos}
        for lista in _LISTAS & cambios.keys():
            cambios[lista] = cambios[lista] or []
        nuevo = anterior.model_copy(
            update={
                **cambios,
                "actualizado_en": momento,
                "control": _marcar(anterior.control, campos, momento),
            }
        )
        # Se valida el modelo entero: un model_copy no pasa por los validadores.
        nuevo = DocumentoPersonaje.model_validate(nuevo.model_dump())
        vivo = vivo_de(nuevo.muerte)
        if proyeccion is not None and "muerte" in campos:
            proyeccion.actualizar_vivo(anterior.slug, vivo)
        self._repo.guardar(ruta, a_xml(nuevo))
        logger.info("xml_editado", extra={"slug": anterior.slug, "campos": campos})
        return self._releer(anterior.slug, vivo)

    def retirar(self, slug: str, proyeccion: ProyeccionVivo | None = None) -> tuple[int, int]:
        """DELETE y Q6: borra el documento y lo relee; (borrados, quedan).

        Sin documento no hay muerte de la que derivar: `vivo` vuelve a desconocido siempre.
        """

        _, xml = self.crudo(slug)
        documento = desde_xml(xml)
        if proyeccion is not None:
            # Sin documento no hay muerte de la que derivar: vuelve a desconocido.
            proyeccion.actualizar_vivo(documento.slug, None)
        borrados = self._repo.borrar(documento.slug)
        quedan = 0 if self._repo.buscar(documento.slug) is None else 1
        logger.info("xml_borrado", extra={"slug": documento.slug, "borrados": borrados})
        return borrados, quedan

    def consultar(
        self,
        consulta: ConsultaXml,
        proyeccion: ProyeccionVivo | None = None,
        ahora: datetime | None = None,
    ) -> ResultadoConsulta:
        """POST /sources/xml/query: ejecuta una consulta del catálogo Q1–Q6.

        El cliente solo elige el identificador; los parámetros se comprueban aquí (todos
        los obligatorios y ninguno más) y viajan a BaseX como variables externas.
        """

        identificador = consulta.query.strip().upper()
        if identificador not in CATALOGO:
            raise QueryNotAllowedError(
                f"'{consulta.query}' no está en el catálogo; usa Q1, Q2, Q3, Q4, Q5 o Q6"
            )
        descripcion, obligatorios = CATALOGO[identificador]
        variables = {k.strip(): v for k, v in consulta.variables.items()}
        # En Q4 un valor vacío es legítimo (retira el campo), pero tiene que venir.
        faltan = [
            n
            for n in obligatorios
            if n not in variables or (n != "valor" and not variables[n].strip())
        ]
        sobran = sorted(set(variables) - set(obligatorios))
        if faltan or sobran:
            detalle = []
            if faltan:
                detalle.append(f"faltan {', '.join(faltan)}")
            if sobran:
                detalle.append(f"sobran {', '.join(sobran)}")
            raise QueryNotAllowedError(f"{identificador}: {'; '.join(detalle)}")

        filas = self._ejecutar(identificador, variables, proyeccion, ahora)
        logger.info("xml_consulta", extra={"query": identificador, "filas": len(filas)})
        id_consulta: IdConsulta = identificador  # type: ignore[assignment]
        return ResultadoConsulta(
            query=id_consulta,
            descripcion=descripcion,
            variables=variables,
            total=len(filas),
            filas=filas,
        )

    def _ejecutar(
        self,
        identificador: str,
        variables: dict[str, str],
        proyeccion: ProyeccionVivo | None,
        ahora: datetime | None,
    ) -> list[dict[str, Any]]:
        """Reparte cada identificador del catálogo a su consulta fija; nada de XQuery libre."""

        if identificador == "Q1":
            casa = variables["casa"].strip()
            coleccion = COLECCION_SIN_CASA if casa.lower() == COLECCION_SIN_CASA else None
            return self._repo.q1_casa(coleccion or coleccion_de(casa))
        if identificador == "Q2":
            texto = limpiar_texto(variables["texto"]) or ""
            if len(texto) > 120:
                raise ValidationFailedError("texto admite como mucho 120 caracteres")
            return self._repo.q2_buscar(texto)
        if identificador == "Q3":
            return self._repo.q3_recuento()
        slug = _slug(variables["slug"])
        if identificador == "Q4":
            return [self._q4(slug, variables["campo"], variables["valor"], proyeccion, ahora)]
        if identificador == "Q5":
            errores = self._repo.q5_validar(slug)
            if errores is None:
                raise CharacterNotFoundError(f"No hay ficha documental para '{slug}'")
            return [{"slug": slug, "valido": not errores, "errores": errores}]
        borrados, quedan = self.retirar(slug, proyeccion)
        return [{"slug": slug, "borrados": borrados, "quedan": quedan}]

    def _q4(
        self,
        slug: str,
        campo: str,
        texto: str,
        proyeccion: ProyeccionVivo | None,
        ahora: datetime | None,
    ) -> dict[str, Any]:
        """Q4: limpia el valor, mueve `vivo` si se toca la muerte y relee lo guardado."""

        campo = campo.strip()
        if campo in CAMPOS_SOLO_LECTURA_XML:
            raise XmlFieldReadOnlyError(f"'{campo}' no se escribe desde la capa XML")
        if campo not in CAMPOS_DOCUMENTALES:
            raise QueryNotAllowedError(
                f"Q4 solo modifica {', '.join(CAMPOS_DOCUMENTALES)}; '{campo}' no lo es"
            )
        valor = _lista_de_variable(texto) if campo in _LISTAS else _valor_campo(campo, texto)
        marcar = campo in CAMPOS_FUENTE_XML
        if proyeccion is not None and campo == "muerte":
            if self._repo.buscar(slug) is None:
                raise CharacterNotFoundError(f"No hay ficha documental para '{slug}'")
            proyeccion.actualizar_vivo(slug, vivo_de(valor if isinstance(valor, str) else None))
        ruta = self._repo.q4_modificar(
            slug, campo, valor, marcar=marcar, ahora=ahora or datetime.now(UTC)
        )
        if ruta is None:
            raise CharacterNotFoundError(f"No hay ficha documental para '{slug}'")
        # Relectura: lo que se devuelve es lo que BaseX tiene guardado, no lo enviado.
        _, xml = self.crudo(slug)
        releido = desde_xml(xml)
        return {
            "slug": slug,
            "coleccion": ruta.split("/", 1)[0],
            "campo": campo,
            "valor": getattr(releido, campo),
            "marcado": campo in releido.editados(),
        }

    def _releer(self, slug: str, vivo: bool | None) -> VistaDocumento:
        """Devuelve el documento tal y como ha quedado en BaseX, no lo que se envió."""

        ruta, xml = self.crudo(slug)
        return VistaDocumento(
            slug=slug,
            coleccion=ruta.split("/", 1)[0],
            ruta=ruta,
            documento=desde_xml(xml),
            vivo=vivo,
        )

    def traza(self, slug: str) -> LayerTrace:
        """Huella sha256 y tamaño del documento para /trace (§4.8)."""

        encontrado = self._repo.buscar(slug)
        if encontrado is None:
            return LayerTrace(capa="basex", presente=False)
        datos = encontrado[1].encode("utf-8")
        return LayerTrace(
            capa="basex",
            presente=True,
            checksum=f"sha256:{hashlib.sha256(datos).hexdigest()}",
            tamano=len(datos),
        )


class FuenteBaseX:
    """Aporta al snapshot ANR1 un XML por documento: xml/<casa>/<slug>.xml."""

    nombre = "basex"
    es_medio = False

    def __init__(self, repositorio: RepositorioBaseX) -> None:
        """Guarda el repositorio de BaseX del que salen los documentos."""

        self._repo = repositorio

    def entradas(self) -> Iterator[EntradaFuente]:
        """Un `EntradaFuente` por documento, con la ruta relativa de su colección."""

        for ruta, xml in self._repo.documentos():
            yield EntradaFuente(f"xml/{ruta}", TipoEntrada.XML, _bloques(xml.encode("utf-8")))


def _bloques(datos: bytes) -> Callable[[], Iterator[bytes]]:
    """Un único bloque: el documento ya está entero en memoria."""

    return lambda: iter([datos])


def ficha_desde_potterdb(
    personaje: Mapping[str, Any], import_id: Any = None
) -> FichaNarrativa | None:
    """Recurso `character` de PotterDB (JSON:API) → ficha narrativa.

    Devuelve None si falta nombre o slug: el importador lo cuenta como descarte.
    La limpieza es la de §4.2 (NFC, trim, nulos y listas sin duplicados); cuando el
    Normalizador de #8 exista, este método debe delegar en él.
    """

    atributos = personaje.get("attributes") or {}
    nombre = limpiar_nombre(atributos.get("name"))
    slug = limpiar_texto(atributos.get("slug"))
    if nombre is None or slug is None or clasificar_rol(atributos) is None:
        return None
    return FichaNarrativa(
        slug=slug,
        casa=limpiar_texto(atributos.get("house")),
        potterdb_id=limpiar_texto(personaje.get("id")),
        import_id=import_id,
        nombre=nombre,
        alias=limpiar_lista(atributos.get("alias_names")),
        nacimiento=formatear_fecha(atributos.get("born")),
        muerte=formatear_fecha(atributos.get("died")),
        familia=limpiar_lista(atributos.get("family_members")),
        puestos=limpiar_lista(atributos.get("jobs")),
        titulos=limpiar_lista(atributos.get("titles")),
    )
