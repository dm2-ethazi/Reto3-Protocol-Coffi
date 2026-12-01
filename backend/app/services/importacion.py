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

from app.models.importacion import InformeImportacion, LoteImportacion
from app.repositories.conexion import Conexion
from app.repositories.postgres import RepositorioPostgres
from app.services.normalizador import Normalizador
from app.services.potterdb import ImportadorPotterDb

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

    def __init__(self, importador: ImportadorPotterDb, normalizador: Normalizador) -> None:
        self._importador = importador
        self._normalizador = normalizador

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
