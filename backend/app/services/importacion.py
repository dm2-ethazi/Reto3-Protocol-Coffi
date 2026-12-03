"""Orquestación de la importación de PotterDB (contrato §4.2, issue #8).

El servicio no conoce ni el transporte HTTP ni la transacción: descarga un lote con el
importador, lo consolida con el repositorio y deja que `ejecutar_importacion` confirme.
Una caída de PotterDB revierte la transacción y deja el informe en `error`, sin filas a
medias (§3: `502 POTTERDB_UNAVAILABLE`).
"""

import logging
import threading
import time
from uuid import UUID

from app.core.errors import AnuarioError, BaseXUnavailableError
from app.models.importacion import InformeImportacion, LoteImportacion
from app.repositories.conexion import Conexion
from app.repositories.postgres import RepositorioPostgres
from app.services.normalizador import Normalizador
from app.services.potterdb import ImportadorPotterDb
from app.services.xml import ServicioXml, ficha_desde_potterdb

logger = logging.getLogger("anuario.importacion")

#: Escritor único: dos importaciones simultáneas no se encolan, la segunda es 409.
_CERROJO = threading.Lock()


def tomar_cerrojo() -> bool:
    """Reserva la importación; False si ya hay otra en curso en este proceso."""

    return _CERROJO.acquire(blocking=False)


def soltar_cerrojo() -> None:
    """Libera la reserva al terminar el trabajo, haya terminado bien o mal."""

    if _CERROJO.locked():
        _CERROJO.release()


class ServicioImportacion:
    """Descarga, normaliza y consolida las páginas de PotterDB."""

    def __init__(
        self,
        importador: ImportadorPotterDb,
        normalizador: Normalizador,
        xml: ServicioXml | None = None,
    ) -> None:
        """Recibe el importador, el normalizador y, si hay BaseX, el servicio para la narrativa."""

        self._importador = importador
        self._normalizador = normalizador
        self._xml = xml

    def descargar(self, import_id: UUID) -> LoteImportacion:
        """Recorre las páginas que cambiaron y normaliza sus fichas."""

        lote = LoteImportacion()
        for pagina in self._importador.paginas(import_id):
            lote.paginas += 1
            if pagina.sin_cambios:
                lote.paginas_sin_cambios += 1
                continue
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
    ) -> None:
        """Escribe las fichas respetando las marcas y cierra el informe de la importación."""

        inicio = time.perf_counter()
        altas = actualizaciones = conservados = lapidas = 0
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
            conservados += len(resultado.campos_conservados)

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
            estado="ok",
        )
        logger.info(
            "potterdb_consolidado",
            extra={
                "import_id": str(import_id),
                "altas": altas,
                "actualizaciones": actualizaciones,
                "conservados_por_edicion": conservados,
                "lapidas": lapidas,
                "duracion_ms": duracion_ms,
            },
        )

    @property
    def con_xml(self) -> bool:
        """Hay capa XML configurada: la importación también regenera los documentos."""

        return self._xml is not None

    def cargar_narrativa(self, lote: LoteImportacion, repo: RepositorioPostgres) -> dict[str, int]:
        """Paso de BaseX (§4.2.2, #12): regenera el documento de cada fila consolidada.

        Corre después de confirmar PostgreSQL, con el slug local y la casa final de la fila
        (que ya respeta su marca), así que el documento cae en la colección correcta. La
        regla de marcas del XML conserva la reseña y los campos editados. `vivo` se
        proyecta desde la muerte del documento. Un fallo no deshace la importación: el
        documento que falte lo lista verify y lo crea reconcile (#15).
        """

        informe = {"alta": 0, "actualizacion": 0, "sin_cambios": 0, "errores": 0}
        if self._xml is None:
            return informe
        for slug, potterdb_id in lote.consolidados:
            narrativa = lote.narrativas.get(potterdb_id)
            if narrativa is None:
                continue
            try:
                fila = repo.detalle(slug)
                resultado = self._xml.cargar_narrativa(
                    narrativa.model_copy(update={"slug": slug, "casa": fila.casa})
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
        logger.info("xml_narrativa_importacion", extra=informe)
        return informe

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
            servicio.consolidar(lote, import_id, repo)
            conexion.commit()
        except Exception:
            _marcar_error(repo, conexion, import_id)
            raise
        servicio.confirmar()
        if servicio.con_xml:
            try:
                servicio.cargar_narrativa(lote, repo)
                conexion.commit()
            except Exception:
                conexion.rollback()
                logger.exception("xml_narrativa_importacion", extra={"import_id": str(import_id)})
        return repo.importacion(import_id)
    finally:
        servicio.cerrar()
        soltar_cerrojo()


def _marcar_error(repo: RepositorioPostgres, conexion: Conexion, import_id: UUID) -> None:
    """Deja el informe en `error` aunque la transacción se haya revertido."""

    try:
        conexion.rollback()
        repo.marcar_error(import_id)
        conexion.commit()
    except Exception:
        logger.exception("importacion_sin_marcar", extra={"import_id": str(import_id)})
