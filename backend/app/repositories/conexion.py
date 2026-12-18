"""Conexión a PostgreSQL y contrato mínimo que consume el repositorio.

El repositorio (#6) no depende de `psycopg` más que en este módulo: recibe cualquier
objeto que cumpla `Conexion`, de modo que las pruebas pueden usar un doble sin base real
y las de integración, la conexión de verdad.
"""

from collections.abc import Mapping, Sequence
from typing import Any, Protocol

import psycopg
from psycopg.rows import dict_row

Parametros = Sequence[Any] | Mapping[str, Any] | None


class Cursor(Protocol):
    """Lo mínimo de un cursor de psycopg que usa el repositorio."""

    @property
    def rowcount(self) -> int:
        """Filas afectadas por la última orden."""
        ...

    def execute(self, consulta: str, parametros: Parametros = None) -> Any:
        """Ejecuta SQL con parámetros enlazados; nunca se concatena texto de usuario."""
        ...

    def fetchone(self) -> Any:
        """Primera fila (dict) o None."""
        ...

    def fetchall(self) -> Any:
        """Todas las filas de la última consulta."""
        ...

    def fetchmany(self, size: int = 1) -> Any:
        """Lote de filas: es lo que permite servir el CSV en streaming sin cargarlo entero."""
        ...

    def close(self) -> None:
        """Cierra el cursor."""
        ...


class Conexion(Protocol):
    """Lo mínimo de una conexión de psycopg que usa el repositorio."""

    def cursor(self) -> Cursor:
        """Abre un cursor nuevo sobre esta conexión."""
        ...

    def commit(self) -> None:
        """Confirma la transacción abierta; lo llama la ruta cuando todo ha ido bien."""
        ...

    def rollback(self) -> None:
        """Revierte lo escrito en la transacción actual."""
        ...


def conectar(dsn: str) -> psycopg.Connection[dict[str, Any]]:
    """Abre una conexión con las filas en forma de diccionario."""

    return psycopg.connect(dsn, row_factory=dict_row)
