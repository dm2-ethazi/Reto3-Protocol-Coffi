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

Contrato §4.4 y §4.2.2 · issue #12. Código: `schemas/anuario.xsd`,
`app/repositories/basex.py` (toda la XQuery), `app/repositories/xml_documento.py`
(modelo ↔ XML), `app/services/xml.py` (regla de marcas) y `app/cli/narrativa.py`.

### Qué guarda BaseX y qué no

Un documento por personaje en la base `anuario`, en la colección de su casa:
`anuario/<casa>/<slug>.xml`, con `gryffindor`, `hufflepuff`, `ravenclaw`, `slytherin` y
`sin-casa`. La casa es la ruta, no un elemento: Q1 no duplica el dato.

| Elemento | Dueño | Importación |
|---|---|---|
| `@slug`, `@potterdb-id`, `nombre`, `alias` | Claves copiadas de PostgreSQL | Siempre se refrescan |
| `@import-id`, `@actualizado-en` | Trazabilidad | Solo cambian si cambia el documento |
| `nacimiento`, `muerte`, `familia/miembro`, `puestos/puesto`, `titulos/titulo` | BaseX (fuente) | Se refrescan salvo marca en `control` |
| `resena` | BaseX (local) | Nunca |
| `control/campo` | BaseX | Nunca: es la marca de §4.2.2 |

```xml
<personaje slug="harry-potter" potterdb-id="9e3f…" import-id="1234…" actualizado-en="2026-11-27T08:00:00Z">
  <nombre>Harry James Potter</nombre>
  <alias>The Boy Who Lived</alias>
  <nacimiento>31 July, 1980</nacimiento>
  <familia><miembro>James Potter (father)</miembro></familia>
  <puestos><puesto>Auror</puesto></puestos>
  <titulos><titulo>The Chosen One</titulo></titulos>
  <resena>Texto editorial local.</resena>
  <control>
    <campo nombre="familia" editado="true" actualizado_en="2026-11-26T09:00:00Z"/>
  </control>
</personaje>
```

### XSD

`schemas/anuario.xsd` exige: slug en minúsculas y guiones; `potterdb-id` e `import-id`
como UUID; textos de una línea sin espacios en los extremos; reseña de 1 a 4000 caracteres; alias
sin duplicados (`xs:unique`); `control` obligatorio con como mucho una marca por campo, y la marca
solo sobre `nacimiento`, `muerte`, `familia`, `puestos` o `titulos`. Un elemento `casa` dentro del
documento no valida. La colección se comprueba en el repositorio contra la lista cerrada.

La validación se hace **en el servidor**, en la misma consulta que escribe
(`validate:xsd-report` y `db:put` en una actualización): si no valida, no se guarda nada y la API
responde `422 XML_VALIDATION_FAILED` con línea, columna y regla.

### Cómo se accede

Por la API REST de BaseX (`POST /rest`). Todas las consultas están en `repositories/basex.py` y
reciben los valores como variables externas: ningún slug ni documento se concatena en la XQuery.

| Método | Qué hace |
|---|---|
| `asegurar_base()` | Crea `anuario` si falta (una vez por proceso) |
| `buscar(slug)` | Ruta y XML del documento, esté en la colección que esté |
| `guardar(ruta, xml, anterior)` | Valida y escribe; si `anterior` es otra ruta, la borra en la misma actualización (cambio de casa) |
| `validar(xml)` | Q5 sin escribir |
| `borrar(slug)` | Q6 |
| `claves()` | `(slug, colección, potterdb_id)` de cada documento, para `verify` (#15) |
| `documentos()` | Todos los documentos, para el snapshot ANR1 |

Errores: sin conexión, credenciales rechazadas o 5xx → `503 BASEX_UNAVAILABLE`; consulta rechazada
→ `500 XML_UPDATE_FAILED` (el detalle va al log, no al cliente).

### Carga de narrativa

`ServicioXml.cargar_narrativa(ficha)` aplica §4.2.2 en el almacén dueño:

1. Busca el documento del slug en cualquier colección.
2. Cada campo de fuente se sustituye salvo si `control` lo marca como editado; si el valor de la
   fuente era distinto, se cuenta en `conservados_por_edicion`.
3. `resena` y `control` se conservan siempre.
4. Si nada cambia, no se escribe (`sin_cambios`) y el documento conserva su `import-id`.
5. Si la casa ha cambiado, el documento se mueve de colección en la misma actualización.
6. Devuelve `vivo`: `false` si hay muerte y `null` (desconocido) si no, para que la importación
   lo proyecte en PostgreSQL.

`ficha_desde_potterdb` traduce un recurso `character` de PotterDB (`born`, `died`,
`family_members`, `jobs`, `titles`, `alias_names`) con la limpieza de §4.2: NFC, trim, vacío a
NULL y listas sin duplicados. Cuando exista el Normalizador de #8 debería delegar en él.

#### CLI

Carga páginas JSON:API ya guardadas como evidencia, sin llamar a PotterDB:

```bash
uv run python -m app.cli.narrativa ../data/raw/potterdb
```

Imprime `{paginas, alta, actualizacion, sin_cambios, descartes, movidos,
conservados_por_edicion, errores}`. Repetirla sin cambios da todo en `sin_cambios`. La colección
sale de la casa de PotterDB; dentro de la importación (#8) debe salir de la casa final de
PostgreSQL, que respeta la marca de `campos_editados`.

### Servicio en Docker

`docker/basex/` parte de la imagen oficial `basex/basexhttp:11.9` y fija usuario y contraseña desde
`BASEX_USER` y `BASEX_PASSWORD` al arrancar (variables externas de XQuery, nada en el log). Los
datos van al volumen `basexdata`.

```bash
docker compose -f ../docker/basex/compose.yaml --env-file ../.env up -d --build
```

El puerto 8984 se publica solo en `127.0.0.1` para desarrollar con la API fuera de Docker; en el
Compose de la demo (#18) no se publica y la API usa `BASEX_URL=http://basex:8984`.

### Pruebas

- `tests/test_xml_documento.py`: ida y vuelta del XML y T-06 con el XSD (alias duplicado, slug,
  UUID, espacios, marca sobre un campo no documental o repetida, `casa` dentro del documento).
- `tests/test_basex.py`: repositorio con un doble HTTP y regla de marcas (reseña y campo marcado
  conservados, sin cambios sin escritura, cambio de casa, documento inválido sin guardar, 503).
- `tests/test_cli_narrativa.py`: CLI con directorio, fichero suelto, descarte y casa desconocida.
- `tests/test_basex_integracion.py` contra un BaseX real (`BASEX_TEST_URL=http://admin:clave@127.0.0.1:8984`):
  carga, Q1–Q3 (T-05), validación en el servidor y movimiento de colección. Borra y recrea la base
  `anuario`: no lo lances contra la de la demo.

Probado contra BaseX 11.9: las dos pruebas de integración pasan y una modificación con
`replace value of node` sobrevive a reiniciar el servidor (T-24).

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
