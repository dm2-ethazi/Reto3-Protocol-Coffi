"""Orquestación de la importación de PotterDB (contrato §4.2, issue #8).

El servicio no conoce ni el transporte HTTP ni la transacción: descarga un lote con el
importador, lo consolida con el repositorio y deja que `ejecutar_importacion` confirme.
Una caída de PotterDB revierte la transacción y deja el informe en `error` con su código
estable, sin filas a medias (§3: `502 POTTERDB_UNAVAILABLE`).

El escritor único no vive aquí: lo impone PostgreSQL con un índice único parcial sobre
`importacion.estado = 'en_curso'`, así que vale para varios workers y contenedores.
"""

import logging
import time
from collections.abc import Callable
from uuid import UUID

from app.core.errors import AnuarioError, BaseXUnavailableError
from app.models.importacion import InformeImportacion, LoteImportacion
from app.models.personaje import FichaFuente
from app.repositories.conexion import Conexion
from app.repositories.postgres import RepositorioPostgres
from app.repositories.xml_documento import limpiar_lista, limpiar_texto
from app.services.descripciones import completar_descripciones
from app.services.media import ServicioMedios
from app.services.normalizador import Normalizador
from app.services.potterdb import ImportadorPotterDb
from app.services.xml import ServicioXml, ficha_desde_potterdb

logger = logging.getLogger("anuario.importacion")

#: Cómo construir la capa de medios sobre la conexión del trabajo de fondo.
FabricaMedios = Callable[[RepositorioPostgres], ServicioMedios]


class ServicioImportacion:
    """Descarga, normaliza y consolida las páginas de PotterDB."""

    def __init__(
        self,
        importador: ImportadorPotterDb,
        normalizador: Normalizador,
        xml: ServicioXml | None = None,
        medios: FabricaMedios | None = None,
    ) -> None:
        """Recibe el importador, el normalizador y, si hay BaseX, el servicio para la narrativa."""

        self._importador = importador
        self._normalizador = normalizador
        self._xml = xml
        self._medios = medios

    def descargar(self, import_id: UUID) -> LoteImportacion:
        """Recorre las páginas que cambiaron y normaliza sus fichas."""

        lote = LoteImportacion()
        for pagina in self._importador.paginas(import_id):
            lote.paginas += 1
            if pagina.sin_cambios:
                # La página se procesa igual: `upsert` la informa como `sin_cambios` sin
                # tocar la fila, y así una reimportación rellena los retratos que falten.
                lote.paginas_sin_cambios += 1
            for recurso in pagina.recursos:
                ficha = self._normalizador.ficha(recurso)
                if ficha is None:
                    lote.descartes += 1
                    continue
                lote.fichas.append(ficha)
                if self._xml is not None:
                    narrativa = ficha_desde_potterdb(recurso, import_id)
                    if narrativa is not None:
                        lote.narrativas[ficha.potterdb_id] = narrativa

        logger.info(
            "potterdb_descargado",
            extra={
                "import_id": str(import_id),
                "paginas": lote.paginas,
                "paginas_sin_cambios": lote.paginas_sin_cambios,
                "fichas": len(lote.fichas),
                "descartes": lote.descartes,
            },
        )
        return lote

    def consolidar(
        self,
        lote: LoteImportacion,
        import_id: UUID,
        repo: RepositorioPostgres,
        *,
        estado: str = "ok",
    ) -> None:
        """Escribe las fichas respetando las marcas y deja los contadores en el informe."""

        inicio = time.perf_counter()
        altas = actualizaciones = conservados = lapidas = retratos = 0
        for ficha in lote.fichas:
            resultado = repo.upsert(ficha, import_id=import_id)
            if resultado.accion == "alta":
                altas += 1
            elif resultado.accion == "actualizacion":
                actualizaciones += 1
            elif resultado.accion == "descartado":
                lapidas += 1
            if resultado.accion != "descartado":
                lote.consolidados.append((resultado.slug, ficha.potterdb_id))
                # También en `sin_cambios`: una ficha sin retrato puede recibir el suyo
                # en una reimportación; `_guardar_retrato` no pisa uno ya guardado.
                if self._guardar_retrato(ficha, resultado.slug, repo):
                    retratos += 1
            conservados += len(resultado.campos_conservados)
        descripciones = completar_descripciones(repo)

        duracion_ms = int((time.perf_counter() - inicio) * 1000)
        repo.cerrar_importacion(
            import_id,
            paginas=lote.paginas,
            altas=altas,
            actualizaciones=actualizaciones,
            conservados_por_edicion=conservados,
            descartes=lote.descartes,
            lapidas=lapidas,
            duracion_ms=duracion_ms,
            estado=estado,
        )
        logger.info(
            "potterdb_consolidado",
            extra={
                "import_id": str(import_id),
                "altas": altas,
                "actualizaciones": actualizaciones,
                "conservados_por_edicion": conservados,
                "lapidas": lapidas,
                "retratos": retratos,
                "descripciones": descripciones,
                "duracion_ms": duracion_ms,
            },
        )

    def _guardar_retrato(
        self,
        ficha: object,
        slug: str,
        repo: RepositorioPostgres,
    ) -> bool:
        """Baja el retrato de la fuente si la ficha no tiene uno, sin pisar el manual.

        Solo se escribe cuando `retrato_ref` está vacío: un retrato añadido o cambiado a
        mano sobrevive a cualquier reimportación. Un fallo de descarga no tumba la
        importación; queda como aviso en el log.
        """

        if self._medios is None:
            return False
        if not isinstance(ficha, FichaFuente) or not ficha.retrato_url:
            return False
        try:
            if repo.detalle(slug).retrato_ref:
                return False
            datos = self._importador.imagen(ficha.retrato_url)
            if not datos:
                return False
            self._medios(repo).guardar_retrato(slug, datos)
            return True
        except AnuarioError as exc:
            # Un retrato ilegible o grande tumba su fila, no la importación; los errores
            # de PostgreSQL sí suben: dejarían la transacción abortada.
            logger.warning(
                "retrato_de_fuente_fallido",
                extra={"slug": slug, "code": exc.code.value},
            )
            return False
        except OSError as exc:
            logger.warning(
                "retrato_de_fuente_ilegible",
                extra={"slug": slug, "motivo": type(exc).__name__},
            )
            return False

    def cargar_narrativa(self, lote: LoteImportacion, repo: RepositorioPostgres) -> dict[str, int]:
        """Paso de BaseX (§4.2.2, #12): regenera el documento de cada fila consolidada.

        Corre después de confirmar PostgreSQL, con el slug local y la casa final de la fila
        (que ya respeta su marca), así que el documento cae en la colección correcta. La
        regla de marcas del XML conserva la reseña y los campos editados. `vivo` se
        proyecta desde la muerte del documento. Un fallo no deshace la importación: el
        documento que falte lo lista verify y lo crea reconcile (#15).
        """

        informe = {"alta": 0, "actualizacion": 0, "sin_cambios": 0, "errores": 0, "conservados": 0}
        if self._xml is None:
            return informe
        for slug, potterdb_id in lote.consolidados:
            narrativa = lote.narrativas.get(potterdb_id)
            if narrativa is None:
                continue
            try:
                fila = repo.detalle(slug)
                resultado = self._xml.cargar_narrativa(
                    # Claves copiadas de la fila, que ya respeta las marcas (§4.4).
                    narrativa.model_copy(
                        update={
                            "slug": slug,
                            "casa": fila.casa,
                            "nombre": limpiar_texto(fila.nombre) or slug,
                            "alias": limpiar_lista(fila.alias),
                        }
                    )
                )
                if resultado.vivo is False or fila.vivo is False:
                    repo.actualizar_vivo(slug, resultado.vivo)
            except BaseXUnavailableError:
                logger.warning("xml_narrativa_cortada", extra={"slug": slug})
                informe["errores"] += 1
                break
            except AnuarioError as exc:
                logger.warning("xml_narrativa_fallo", extra={"slug": slug, "code": exc.code})
                informe["errores"] += 1
                continue
            informe[resultado.accion] += 1
            informe["conservados"] += len(resultado.conservados_por_edicion)
        logger.info("xml_narrativa_importacion", extra=informe)
        return informe

    @property
    def con_xml(self) -> bool:
        """Hay capa XML configurada: la importación también regenera los documentos."""

        return self._xml is not None

    def confirmar(self) -> None:
        """Fija la evidencia; solo se llama cuando la transacción ya confirmó."""

        self._importador.confirmar()

    def cerrar(self) -> None:
        """Cierra el cliente HTTP del importador."""

        self._importador.cerrar()


def ejecutar_importacion(
    servicio: ServicioImportacion,
    repo: RepositorioPostgres,
    conexion: Conexion,
    import_id: UUID,
) -> InformeImportacion | None:
    """Importación completa: descargar, consolidar, confirmar la transacción y el informe."""

    try:
        try:
            lote = servicio.descargar(import_id)
            # Con BaseX la pasada sigue `en_curso` hasta escribir los documentos: así el
            # informe `ok` ya trae los conservados de los dos almacenes.
            servicio.consolidar(
                lote, import_id, repo, estado="en_curso" if servicio.con_xml else "ok"
            )
            conexion.commit()
        except Exception as exc:
            _marcar_error(repo, conexion, import_id, exc)
            raise
        conservados_xml = 0
        try:
            servicio.confirmar()
            if servicio.con_xml:
                try:
                    conservados_xml = servicio.cargar_narrativa(lote, repo)["conservados"]
                    conexion.commit()
                except Exception:
                    conexion.rollback()
                    logger.exception(
                        "xml_narrativa_importacion", extra={"import_id": str(import_id)}
                    )
        finally:
            if servicio.con_xml:
                repo.finalizar_importacion(import_id, conservados_xml=conservados_xml)
                conexion.commit()
        return repo.importacion(import_id)
    finally:
        servicio.cerrar()


def _marcar_error(
    repo: RepositorioPostgres,
    conexion: Conexion,
    import_id: UUID,
    exc: Exception,
) -> None:
    """Deja el informe en `error` con su código estable aunque la transacción revierta."""

    codigo = exc.code.value if isinstance(exc, AnuarioError) else "INTERNAL_ERROR"
    try:
        conexion.rollback()
        repo.marcar_error(import_id, codigo)
        conexion.commit()
    except Exception:
        logger.exception("importacion_sin_marcar", extra={"import_id": str(import_id)})
