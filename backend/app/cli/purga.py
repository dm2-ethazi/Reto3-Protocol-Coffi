"""Purga el anuario docente: borra el «resto» y actualiza varitas, rol y narrativa.

    uv run python -m app.cli.purga            # simulación
    uv run python -m app.cli.purga --aplicar  # escribe

Recorre la evidencia cruda de PotterDB (`data/raw/potterdb`):

* Las filas vivas que no son alumnado ni profesorado se borran de verdad: documento en
  BaseX, fila en PostgreSQL, medio en la tabla y ficheros en `data/media/<slug>/`.
* Las filas de alumnado y profesorado se actualizan con la varita de texto, el rol
  canónico y la narrativa con fechas y lugares en el formato nuevo.

Las lápidas anteriores no se tocan. Antes de aplicar conviene exportar un snapshot ANR1.
"""

from __future__ import annotations

import argparse
import json
import shutil
import sys
from collections.abc import Iterable, Sequence
from pathlib import Path
from typing import Any, Final

from app.core.config import get_settings
from app.core.limpieza import ROLES
from app.core.limpieza import rol as normalizar_rol
from app.core.rutas import confinada
from app.models.documento import FichaNarrativa
from app.repositories.basex import crear_repositorio_basex
from app.repositories.conexion import conectar
from app.services.normalizador import Normalizador
from app.services.xml import ServicioXml, ficha_desde_potterdb

_LECTURA_FILAS: Final[str] = (
    "SELECT slug, potterdb_id, rol, casa, retrato_ref, video_ref"
    " FROM personaje WHERE borrado_en IS NULL ORDER BY id"
)
_BORRAR_FILA: Final[str] = "DELETE FROM personaje WHERE slug = %s AND borrado_en IS NULL"
_BORRAR_MEDIOS: Final[str] = "DELETE FROM medio WHERE slug = %s"
_ACTUALIZAR: Final[str] = (
    "UPDATE personaje SET rol = %s, varitas = %s, actualizado_en = now()"
    " WHERE slug = %s AND borrado_en IS NULL"
)


def _paginas(fuente: Path) -> Iterable[dict[str, Any]]:
    """Recursos de todas las páginas de evidencia, en orden de fichero."""

    rutas = sorted(fuente.rglob("pagina-*.json")) or sorted(fuente.glob("*.json"))
    for ruta in rutas:
        if ruta.name == "indice.json":
            continue
        try:
            datos = json.loads(ruta.read_text(encoding="utf-8"))
        except (OSError, ValueError):
            continue
        contenido = datos.get("data", []) if isinstance(datos, dict) else []
        if isinstance(contenido, dict):
            contenido = [contenido]
        yield from (recurso for recurso in contenido if isinstance(recurso, dict))


def evidencia(
    fuente: Path,
) -> tuple[dict[str, FichaNarrativa], dict[str, str | None], dict[str, str | None]]:
    """Narrativa, texto de varitas y rol de cada `potterdb_id` desde la evidencia."""

    narrativas: dict[str, FichaNarrativa] = {}
    varitas: dict[str, str | None] = {}
    roles: dict[str, str | None] = {}
    normalizador = Normalizador()
    for recurso in _paginas(fuente):
        identificador = recurso.get("id")
        if not isinstance(identificador, str):
            continue
        narrativa = ficha_desde_potterdb(recurso)
        if narrativa is not None:
            narrativas[identificador] = narrativa
        ficha = normalizador.ficha(recurso)
        roles[identificador] = ficha.rol if ficha is not None else None
        varitas[identificador] = ficha.varitas if ficha is not None else None
    return narrativas, varitas, roles


def _borrar_ficheros(media_dir: Path, slug: str, refs: Iterable[str | None]) -> int:
    """Borra los ficheros de medio de un slug sin salir de `data/media`."""

    borrados = 0
    for ref in refs:
        if not ref:
            continue
        ruta = confinada(media_dir, ref, con_prefijo=True)
        if ruta is None:
            continue
        if ruta.is_file():
            ruta.unlink(missing_ok=True)
            borrados += 1
    carpeta = confinada(media_dir, slug)
    if carpeta is not None and "/" not in slug and carpeta.is_dir():
        for fichero in carpeta.rglob("*"):
            if fichero.is_file():
                borrados += 1
        shutil.rmtree(carpeta, ignore_errors=True)
    return borrados


def ejecutar(*, aplicar: bool) -> dict[str, Any]:
    """Recorre las filas vivas y devuelve el informe; escribe solo si `aplicar`."""

    settings = get_settings()
    if not settings.database_url:
        raise SystemExit("Falta DATABASE_URL")
    narrativas, varitas, roles_evidencia = evidencia(settings.potterdb_dir)

    basex = crear_repositorio_basex(settings)
    xml = ServicioXml(basex) if basex is not None else None
    conexion = conectar(settings.database_url)
    resumen: dict[str, Any] = {
        "aplicar": aplicar,
        "vivas": 0,
        "purgadas": 0,
        "actualizadas": 0,
        "sin_evidencia": 0,
        "documentos_borrados": 0,
        "ficheros_borrados": 0,
        "errores": 0,
    }
    try:
        cursor = conexion.cursor()
        cursor.execute(_LECTURA_FILAS)
        filas = cursor.fetchall()
        cursor.close()
        resumen["vivas"] = len(filas)

        # Primero Borrar documentos de BaseX: si falla, no se borra nada en PostgreSQL.
        purga: list[dict[str, Any]] = []
        for fila in filas:
            slug = str(fila["slug"])
            potterdb_id = str(fila.get("potterdb_id") or "")
            narrativa = narrativas.get(potterdb_id)
            rol = roles_evidencia.get(potterdb_id) or normalizar_rol(fila.get("rol"))
            if rol not in ROLES:
                purga.append(dict(fila))
                continue
            if not aplicar:
                continue
            try:
                if xml is not None:
                    resumen["documentos_borrados"] += 0  # se cuenta solo en la purga
                cursor = conexion.cursor()
                cursor.execute(
                    _ACTUALIZAR,
                    (rol, varitas.get(str(fila.get("potterdb_id") or "")), slug),
                )
                cursor.close()
                resumen["actualizadas"] += 1
                if xml is not None and narrativa is not None:
                    xml.cargar_narrativa(
                        FichaNarrativa(
                            slug=slug,
                            casa=fila.get("casa"),
                            potterdb_id=fila.get("potterdb_id"),
                            nombre=narrativa.nombre,
                            alias=narrativa.alias,
                            nacimiento=narrativa.nacimiento,
                            muerte=narrativa.muerte,
                            familia=narrativa.familia,
                            puestos=narrativa.puestos,
                            titulos=narrativa.titulos,
                        )
                    )
                elif narrativa is None:
                    resumen["sin_evidencia"] += 1
            except Exception as exc:  # noqa: BLE001 - el informe dice cuántas fallaron
                resumen["errores"] += 1
                print(f"error con {slug}: {type(exc).__name__}", file=sys.stderr)
        resumen["purgadas"] = len(purga)
        if not aplicar:
            conexion.rollback()
            return resumen

        for fila in purga:
            slug = str(fila["slug"])
            try:
                if xml is not None:
                    resumen["documentos_borrados"] += xml.borrar(slug)
                cursor = conexion.cursor()
                cursor.execute(_BORRAR_MEDIOS, (slug,))
                cursor.execute(_BORRAR_FILA, (slug,))
                cursor.close()
                resumen["ficheros_borrados"] += _borrar_ficheros(
                    settings.media_dir,
                    slug,
                    (fila.get("retrato_ref"), fila.get("video_ref")),
                )
            except Exception as exc:  # noqa: BLE001 - se informa y se sigue
                conexion.rollback()
                resumen["errores"] += 1
                print(f"error al purgar {slug}: {type(exc).__name__}", file=sys.stderr)
        conexion.commit()
    except Exception:
        conexion.rollback()
        raise
    finally:
        conexion.close()
    return resumen


def main(argv: Sequence[str] | None = None) -> int:
    """Entrada de consola: 0 si fue bien y 2 si faltan datos de configuración."""

    parser = argparse.ArgumentParser(description=__doc__.splitlines()[0])
    parser.add_argument(
        "--aplicar",
        action="store_true",
        help="escribe en PostgreSQL, BaseX y data/media; sin esta opción solo simula",
    )
    args = parser.parse_args(argv)
    settings = get_settings()
    if not settings.database_url or not settings.potterdb_dir.is_dir():
        print("Falta DATABASE_URL o la evidencia de PotterDB", file=sys.stderr)
        return 2
    resumen = ejecutar(aplicar=args.aplicar)
    print(json.dumps(resumen, ensure_ascii=False, indent=2))
    return 0 if resumen["errores"] == 0 else 1


if __name__ == "__main__":  # pragma: no cover - entrada de consola
    raise SystemExit(main())
