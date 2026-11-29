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

    def execute(self, consulta: str, parametros: Parametros = None) -> Any: ...

    def fetchone(self) -> Any: ...

    def fetchall(self) -> Any: ...

    def fetchmany(self, size: int = 1) -> Any: ...

    def close(self) -> None: ...


class Conexion(Protocol):
    """Lo mínimo de una conexión de psycopg que usa el repositorio."""

    def cursor(self) -> Cursor: ...

    def commit(self) -> None: ...

    def rollback(self) -> None: ...


def conectar(dsn: str) -> psycopg.Connection[dict[str, Any]]:
    """Abre una conexión con las filas en forma de diccionario."""

    return psycopg.connect(dsn, row_factory=dict_row)
