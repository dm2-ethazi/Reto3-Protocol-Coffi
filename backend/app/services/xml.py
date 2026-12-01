"""ServicioXml: ficha documental en BaseX y carga de la narrativa (contrato §4.4, #12).

La narrativa son los campos que PostgreSQL no guarda: nacimiento, muerte, familia,
puestos y títulos (de PotterDB) y la reseña (siempre local). Cargarla aplica la regla
de §4.2.2 en el almacén dueño: se sustituye cada campo de fuente salvo el que tenga
`editado="true"` en control, y se conservan siempre la reseña y el control.
"""

import hashlib
import logging
from collections.abc import Callable, Iterator, Mapping
from datetime import UTC, datetime
from typing import Any

from app.core.errors import CharacterNotFoundError
from app.models.documento import (
    CAMPOS_FUENTE_XML,
    DocumentoPersonaje,
    FichaNarrativa,
    ResultadoNarrativa,
)
from app.models.trace import LayerTrace
from app.repositories.anr1 import TipoEntrada
from app.repositories.basex import RepositorioBaseX
from app.repositories.xml_documento import (
    a_xml,
    coleccion_de,
    desde_xml,
    limpiar_lista,
    limpiar_texto,
    ruta_documento,
)
from app.services.snapshots import EntradaFuente

logger = logging.getLogger("anuario.xml")


def _contenido(documento: DocumentoPersonaje) -> dict[str, Any]:
    """Lo que cuenta como cambio: todo salvo import-id y la fecha de actualización."""

    return documento.model_dump(exclude={"import_id", "actualizado_en"})


class ServicioXml:
    """Orquesta el repositorio de BaseX; no conoce HTTP ni XQuery."""

    def __init__(self, repositorio: RepositorioBaseX) -> None:
        self._repo = repositorio

    def documento(self, slug: str) -> tuple[str, DocumentoPersonaje]:
        """(colección, documento) del slug o CHARACTER_NOT_FOUND."""

        encontrado = self._repo.buscar(slug)
        if encontrado is None:
            raise CharacterNotFoundError(f"No hay ficha documental para '{slug}'")
        ruta, xml = encontrado
        return ruta.split("/", 1)[0], desde_xml(xml)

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
            vivo=False if nuevo.muerte else None,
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

    def traza(self, slug: str) -> LayerTrace:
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
        self._repo = repositorio

    def entradas(self) -> Iterator[EntradaFuente]:
        for ruta, xml in self._repo.documentos():
            yield EntradaFuente(f"xml/{ruta}", TipoEntrada.XML, _bloques(xml.encode("utf-8")))


def _bloques(datos: bytes) -> Callable[[], Iterator[bytes]]:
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
    nombre = limpiar_texto(atributos.get("name"))
    slug = limpiar_texto(atributos.get("slug"))
    if nombre is None or slug is None:
        return None
    return FichaNarrativa(
        slug=slug,
        casa=limpiar_texto(atributos.get("house")),
        potterdb_id=limpiar_texto(personaje.get("id")),
        import_id=import_id,
        nombre=nombre,
        alias=limpiar_lista(atributos.get("alias_names")),
        nacimiento=limpiar_texto(atributos.get("born")),
        muerte=limpiar_texto(atributos.get("died")),
        familia=limpiar_lista(atributos.get("family_members")),
        puestos=limpiar_lista(atributos.get("jobs")),
        titulos=limpiar_lista(atributos.get("titles")),
    )
