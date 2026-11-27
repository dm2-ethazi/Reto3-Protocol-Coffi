# API del Anuario

FastAPI por capas para el Anuario Digital de Hogwarts. En este issue (#1) la API
expone salud, traza y OpenAPI; las capas de persistencia llegan en #2, #6, #12 y #14.

## Arranque

```bash
cd backend
uv sync --locked
uv run uvicorn app.main:app --host 127.0.0.1 --port 8000
```

Copia `.env.example` a `.env` en la raíz del repositorio y cambia los tokens. La API
lee `.env` desde `backend/` o desde la raíz; `.env` está ignorado por Git.

## Rutas

| Método | Ruta | Token | Respuesta |
|---|---|---|---|
| GET | `/health` | No | `{estado, version, capas}` |
| GET | `/api/v1/characters/{slug}/trace` | Sí | Presencia y checksum por capa |
| POST | `/api/v1/snapshots` | Sí | `202 {snapshot_id, modo}`: exporta o restaura ANR1 v2 ([formato](#snapshot-binario-anr1-v2-14)) |
| GET | `/openapi.json` | No | Esquema OpenAPI |
| GET | `/docs` | No | Documentación interactiva |

```bash
curl http://127.0.0.1:8000/health
curl -H "Authorization: Bearer <token>" \
  http://127.0.0.1:8000/api/v1/characters/harry-potter/trace
```

## BaseX y narrativa (#12)

```bash
docker compose -f ../docker/basex/compose.yaml --env-file ../.env up -d --build
uv run python -m app.cli.narrativa ../data/raw/potterdb   # o una página JSON suelta
```

Detalle del documento, el XSD y la carga en [docs/basex.md](../docs/basex.md).

## Calidad

```bash
uv run ruff check .
uv run ruff format --check .
uv run mypy .
uv run pytest
BASEX_TEST_URL=http://admin:clave@127.0.0.1:8984 uv run pytest tests/test_basex_integracion.py
```

`pytest` exige cobertura ≥ 85 %. Los errores siempre tienen la forma
`{code, message, request_id}` y los logs JSON filtran tokens y contraseñas.

## Snapshot binario ANR1 v2 (#14)

Contrato §4.5 · issue #14. Implementación: `app/repositories/anr1.py` (formato) y
`app/services/snapshots.py` (fuentes, exportación, verificación y restauración).

ANR1 v2 **no** es el almacén diario de nada: los retratos y vídeos viven en `data/media`, la
identidad en PostgreSQL y la ficha documental en BaseX. El snapshot empaqueta el anuario completo
en un único fichero verificable para exportarlo y restaurarlo sin red. Si el snapshot y la base
discrepan, manda la base y el snapshot se regenera.

### Qué contiene

| Ruta dentro del snapshot | Tipo | Origen |
|---|---|---|
| `manifest.json` | 0 · manifiesto | Generado al cerrar: id, fecha, versión de la API, fuentes, tablas, nº de entradas, `incluye_medios` y `sha256_conjunto` |
| `csv/<tabla>.csv` | 1 · CSV | `COPY <tabla> TO STDOUT` de `casa`, `importacion`, `personaje` y `medio` (UTF-8, cabecera, RFC 4180, `\N` para NULL) |
| `xml/<casa>/<slug>.xml` | 2 · XML | Documentos de la colección `anuario` de BaseX (llega con #12) |
| `media/<…>` | 3 · medio | Ficheros de `data/media`; se omiten con `incluir_medios: false` |

El CSV por tabla es el formato que acepta `COPY … FROM`, así que restaurar en una base limpia no
necesita conversión. No es el CSV de 23 columnas de `/exports/csv` (#9), que es para personas.

### Disposición del fichero

Todo en big-endian.

```
0    cabecera (32 B)
32   datos de cada entrada, seguidos y sin relleno
M    manifiesto JSON (también es una entrada del índice)
I    índice + CRC32 del índice (fin del fichero)
```

#### Cabecera

| Offset | Campo | Tipo | Contenido |
|---|---|---|---|
| 0 | magic | 4 B ASCII | `ANR1` |
| 4 | version | uint8 | `2` |
| 5 | flags | uint8 | bit 0: incluye medios; el resto, 0 |
| 6 | reservado | uint16 | 0 |
| 8 | record_count | uint32 | entradas del índice (manifiesto incluido) |
| 12 | index_offset | uint64 | posición del índice |
| 20 | manifest_offset | uint64 | posición del manifiesto |
| 28 | crc_header | uint32 | CRC32 de los 28 bytes anteriores |

#### Entrada del índice

Ordenadas por ruta. Tras la última entrada va un `uint32` con el CRC32 de todo el índice.

| Campo | Tipo |
|---|---|
| ruta_len | uint16 |
| ruta | UTF-8, relativa POSIX, sin `..` ni `\`, máx. 512 B |
| tipo | uint8 (0 manifiesto, 1 CSV, 2 XML, 3 medio, 4 JSON) |
| offset | uint64 |
| longitud | uint64 |
| crc32 | uint32 |
| sha256 | 32 B |

`sha256_conjunto` (en el manifiesto) es el sha256 de las líneas `ruta\0sha256\n` de todas las
entradas de datos ordenadas por ruta: cubre el conjunto sin tener que releer el fichero entero.

### Protocolo de escritura

1. Un solo escritor: cerrojo `data/anr1/.lock` (`flock`, o `msvcrt` en Windows) más un cerrojo
   de hilo. Un segundo snapshot simultáneo recibe `409 SNAPSHOT_IN_PROGRESS`.
2. Se escribe en un temporal del mismo directorio, calculando CRC32 y sha256 de cada entrada por
   bloques de 1 MB (un vídeo nunca se carga entero en memoria).
3. Se añaden manifiesto, índice y cabecera, `fsync` y `os.replace` al nombre final
   `data/anr1/<snapshot_id>.anr`. Si algo falla antes, el temporal se borra y no se publica nada.

### Lectura y verificación

El lector comprueba en este orden: tamaño mínimo, magic, CRC de la cabecera, versión, bits
reservados, que el índice cae dentro del fichero, CRC del índice, que cada ruta es válida y que
cada entrada cae dentro de la zona de datos. Solo entonces lee datos. Un snapshot truncado o con el
índice alterado falla aquí con `BINARY_CORRUPTED`.

Cada entrada se verifica entera (CRC32 y sha256) **antes** de entregar su primer byte: una entrada
dañada nunca devuelve datos parciales. El error nombra la entrada (`La entrada
'media/harry-potter/video.mp4' no cuadra con su CRC32`).

### Restauración

`POST /api/v1/snapshots {"modo": "restore", "snapshot_id": "…"}`:

1. Verifica el snapshot completo; si algo falla, no escribe nada.
2. Extrae en `data/restored/.<id>.tmp/` y publica con `os.replace` en `data/restored/<id>/`.
3. Cada ruta se resuelve y se confina a ese directorio; se rechazan rutas absolutas, `..`,
   barras invertidas y cualquier enlace simbólico en el camino o en `data/restored`.

La carga de los CSV restaurados en una base limpia (`COPY … FROM` en el orden del manifiesto) y la
comparación de `row_hash` quedan para la integración con las migraciones.

### API

| Método | Ruta | Respuesta |
|---|---|---|
| POST | `/api/v1/snapshots` | `202 {snapshot_id, modo}`; `modo` = `export` o `restore` |

```bash
curl -X POST -H "Authorization: Bearer $TOKEN" -H "Content-Type: application/json" \
  -d '{"modo": "export", "incluir_medios": false}' http://127.0.0.1:8000/api/v1/snapshots
```

El resultado queda en el log (`anr1_exportado`, `anr1_restaurado`, `anr1_fallo`) y en
`data/anr1/<id>.<modo>.json` (estado, cliente, fechas, resumen o código de error). El fichero
`.anr` nunca se sirve por la API pública.

`GET /characters/{slug}/trace` usa el último snapshot para la capa `anr1`: presente si contiene el
XML o algún medio del personaje, con el sha256 del XML como checksum.

### Errores

| Código | HTTP | Cuándo |
|---|---|---|
| `BINARY_CORRUPTED` | 422 | Cabecera, índice o entrada que no cuadran; versión desconocida; snapshot truncado |
| `SNAPSHOT_NOT_FOUND` | 404 | Id con formato inválido o snapshot inexistente |
| `SNAPSHOT_IN_PROGRESS` | 409 | Ya hay un export o restore en curso |

### Pruebas

`tests/test_anr1_formato.py`, `test_snapshots.py` y `test_snapshots_api.py`:

- T-03: 100 entradas de ida y vuelta, bytes idénticos y acceso directo a la última por el índice.
- T-04: un byte alterado da `BINARY_CORRUPTED` con el nombre de la entrada y las demás se siguen
  leyendo.
- Cabecera alterada, magic incorrecto, versión 3, bits reservados, truncado, índice mal formado,
  entrada fuera de la zona de datos.
- Snapshot sin medios, rutas peligrosas, escritura fallida a medias, cerrojo entre hilos y procesos,
  restauración confinada y sin datos parciales.

## Repositorio PostgreSQL (#6)

`app/repositories/postgres.py` accede a PostgreSQL 16 con SQL explícito y sin ORM:
listado con filtros, detalle, casas, upsert idempotente por `potterdb_id`, las consultas
Q1–Q5 de §5.2 y `PATCH` que escribe el valor y su marca en `campos_editados`.
El repositorio no confirma ni revierte: la transacción la cierra quien lo usa.

```bash
DATABASE_URL=postgresql://anuario:clave@127.0.0.1:5432/anuario bash sql/apply.sh

# Pruebas de integración contra PostgreSQL real; sin la variable se saltan.
POSTGRES_TEST_URL=postgresql://anuario:clave@127.0.0.1:5432/anuario uv run pytest
```
