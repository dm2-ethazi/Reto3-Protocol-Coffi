import logging
from collections.abc import Callable, Mapping
from typing import Final

import psycopg
from psycopg.rows import dict_row

from app.core.errors import PersistenceIncompleteError
from app.models.trace import LayerTrace

logger = logging.getLogger("anuario.probes")

# La huella de la fila es su row_hash (sha256 de los campos de fuente, §4.2.2); el tamaño
# es el del registro tal y como lo serializa PostgreSQL.
_TRAZA_POSTGRES: Final[str] = (
    "SELECT p.row_hash, octet_length(p::text) AS tamano"
    " FROM personaje p WHERE p.slug = %s AND p.borrado_en IS NULL"
)


class UnavailableProbe:
    """Capa no configurada: responde ausente sin inventar datos."""

    def __init__(self, capa: str) -> None:
        self.capa = capa

    def consultar(self, slug: str) -> LayerTrace:
        """No hay almacén todavía; el slug no se usa."""

        del slug
        return LayerTrace(capa=self.capa, presente=False)


class FuncionProbe:
    """Adapta una función `slug -> LayerTrace` (por ejemplo ServicioAnr1.traza)."""

    def __init__(self, capa: str, consulta: Callable[[str], LayerTrace]) -> None:
        self.capa = capa
        self._consulta = consulta

    def consultar(self, slug: str) -> LayerTrace:
        return self._consulta(slug)


class PostgresProbe:
    """Presencia y huella de la fila en PostgreSQL, con una conexión por consulta.

    Si la base no responde la traza no puede afirmar que el personaje no existe: se
    informa PERSISTENCE_INCOMPLETE en vez de devolver un 404 engañoso.
    """

    capa = "postgresql"

    def __init__(self, dsn: str, *, timeout_s: int = 3) -> None:
        self._dsn = dsn
        self._timeout_s = timeout_s

    def consultar(self, slug: str) -> LayerTrace:
        try:
            with psycopg.connect(
                self._dsn, row_factory=dict_row, connect_timeout=self._timeout_s
            ) as conexion:
                cursor = conexion.cursor()
                try:
                    cursor.execute(_TRAZA_POSTGRES, [slug])
                    fila = cursor.fetchone()
                finally:
                    cursor.close()
        except (psycopg.Error, OSError) as exc:
            logger.warning("traza_postgres", extra={"error": type(exc).__name__})
            raise PersistenceIncompleteError(
                "PostgreSQL no responde: no se puede leer la traza"
            ) from exc
        if not isinstance(fila, Mapping):
            return LayerTrace(capa=self.capa, presente=False)
        return LayerTrace(
            capa=self.capa,
            presente=True,
            checksum=f"sha256:{fila['row_hash']}",
            tamano=int(fila["tamano"]),
        )
