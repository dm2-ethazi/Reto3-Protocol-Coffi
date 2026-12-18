# API del Anuario

FastAPI por capas para el Anuario Digital de Hogwarts. Las capas de persistencia, BaseX,
CSV, snapshot ANR1, medios y persistencia están implementadas en `app/` y se describen en
las secciones siguientes.

## Arranque

```bash
cd backend
uv sync --locked
uv run uvicorn app.main:app --host 127.0.0.1 --port 8000 --no-proxy-headers
```

Copia `.env.example` a `.env` en la raíz del repositorio y cambia los tokens. La API
lee `.env` desde `backend/` o desde la raíz; `.env` está ignorado por Git.

## Acceso y actualización desde la migración 015

1. Guarda una copia de la base y detén la API con `docker compose stop api`. Conserva
   los volúmenes y las credenciales de PostgreSQL existentes. Reserva el nombre
   `coffi_api` para el servicio, sin reutilizar una cuenta existente.
2. En el `.env` de la raíz, añade `API_DB_PASSWORD` con un valor hexadecimal aleatorio
   de 32 bytes distinto de `POSTGRES_PASSWORD`. Esta última clave queda en PostgreSQL y el
   migrador. Revisa `API_SCOPES` porque los clientes omitidos se quedan en lectura.
   Elimina la variable obsoleta `API_USERS`. Se ignora si aún existe.
3. En instalaciones nuevas configura `ADMIN_INICIAL_PASSWORD` (mínimo 12 caracteres)
   o la cuenta protegida. Ejecuta `docker compose up -d --build` en la raíz.
   El migrador ejecuta `sql/016_permisos.sh`, aplica las migraciones, retira los tokens
   de usuario anteriores y crea o actualiza el rol de la API. Se conservan las cuentas,
   sus hashes y los datos. No ejecutes una versión antigua de la API con el esquema nuevo.
4. Si el log avisa de la clave inicial retirada, ejecuta
   `docker compose exec api python -m app.cli.usuarios --cambiar admin`. El comando pide
   la nueva contraseña dos veces sin eco. La clave heredada queda bloqueada incluso
   antes del cambio. Para crear otra cuenta usa `--crear nombre --rol basico`.
5. Verifica el acceso y vuelve a iniciar sesión en cada cliente. Puedes retirar
   `ADMIN_INICIAL_PASSWORD` una vez creada la cuenta. Cambiar esa variable no modifica
   cuentas existentes.

El script de permisos se ejecuta en cada arranque del migrador. Concede lectura del
catálogo, operaciones de datos en las tablas de aplicación y uso de secuencias.
Retira `CREATE` de `PUBLIC` en el esquema `public` de esta base dedicada. El rol de
servicio no administra el esquema ni las migraciones. Fuera de Compose, ejecuta el
script con `DATABASE_URL` del migrador y `API_DB_PASSWORD`, y usa en la API una
`DATABASE_URL` de `coffi_api` con esa misma clave.

### Sesiones y permisos

`POST /api/v1/auth/token` admite `usuario`, `password` y el booleano opcional
`recordar`. Devuelve `token`, `cliente`, `scopes`, `rol` y `caduca_en`. Usa el token
como Bearer. Cada inicio crea una sesión distinta de 12 horas (`SESION_HORAS`) o
30 días con `recordar=true` (`SESION_RECORDAR_DIAS`). PostgreSQL conserva el SHA-256
del token. Las sesiones caducadas se rechazan en cada petición y se purgan al arrancar
y al iniciar sesión. Tras un 401 `UNAUTHORIZED`, vuelve a pedir credenciales.

`POST /api/v1/auth/logout` cierra la sesión actual. El rol administrador puede cerrar
todas las de una cuenta con `DELETE /api/v1/auth/users/{usuario}/sessions`. Ambos
devuelven 204. Cambiar contraseña, rol o estado también revoca todas las sesiones.
El alta de una cuenta devuelve solo sus datos públicos. Todas las rutas de copias,
incluidas las consultas y descargas, requieren permiso `admin`.

`API_TOKENS` identifica clientes fijos. Unity solo lee personajes y sus medios.
No hay una sala pública. La documentación local se oculta con 404 ante cabeceras
de reenvío, salvo con `API_DOCS_PUBLICAS=true`. Mantén la escucha en la interfaz local
y asegúrate de que el relevo añade esas cabeceras.

## Defensas contra el abuso (`§6.1`)

Dos middlewares en `app/core/defensas.py` cortan el abuso antes de llegar a la lógica:

| Defensa | Por defecto | Respuesta | Variable |
|---|---|---|---|
| Peticiones por cliente autenticado | 600 por minuto | `429 RATE_LIMITED` con `Retry-After` | `API_RATE_LIMIT_REQUESTS` |
| Peticiones por IP sin token | 120 por minuto | `429 RATE_LIMITED` con `Retry-After` | `API_RATE_LIMIT_ANONYMOUS` |
| Canjes de `/auth/token` por IP | 10 por minuto | `429 RATE_LIMITED` | `API_RATE_LIMIT_AUTH_REQUESTS` |
| Ventana del contador | 60 s | — | `API_RATE_LIMIT_WINDOW_S` |
| Cuerpo en rutas JSON | 1 MB | `413 PAYLOAD_TOO_LARGE` | `API_MAX_BODY_BYTES` |
| Cuerpo en rutas de medios | 16 MB | `413 PAYLOAD_TOO_LARGE` | `API_MAX_BODY_MEDIA_BYTES` |

Cada Bearer consume cuota por huella y por dirección de conexión, incluso si es
inválido. El acceso con contraseña tiene su propia cuota por dirección. Uvicorn se
inicia con `--no-proxy-headers` para impedir que `X-Forwarded-For` suplante al cliente.
Una misma dirección admite diez veces la cuota de un cliente, porque un aula comparte IP.

Por el relevo todas las conexiones llegan desde el equipo local. Para limitar a cada
visitante por separado, despliega el Worker de `relay/` y después pon
`API_CONFIAR_RELEVO=true`. El orden importa: un Worker anterior no descarta la cabecera
`X-Coffi-IP` y permitiría falsearla. Sin activarlo, quienes entran por el relevo
comparten cuota. Cuando se alcanzan
20 000 claves activas se rechazan claves nuevas hasta que se liberen ventanas.
`/health` queda fuera de las cuotas. Los límites de tamaño también se aplican por
trozos. Se rechazan los cuerpos JSON con más de 64 niveles.

La cuota es por proceso. El despliegue actual arranca un solo uvicorn, así que la cuota
es la del servicio; con varios workers habría una cuota por worker.

## Rutas

| Método | Ruta | Token | Respuesta |
|---|---|---|---|
| GET | `/health` | No | `{estado, version, capas}`; la versión va vacía y no se publica el motivo de un fallo |
| POST | `/api/v1/auth/token` | No | Inicia una sesión con caducidad |
| GET | `/api/v1/characters/{slug}/trace` | Sí | Presencia y checksum por capa |
| GET | `/api/v1/exports/csv/characters` | Sí | CSV de 23 columnas en streaming ([#9](#csv-de-personajes-9)) |
| POST | `/api/v1/imports/csv?modo=merge` | Sí | `202 {import_id, altas, actualizaciones, …}`: importa el CSV |
| POST | `/api/v1/snapshots` | Sí | `202 {snapshot_id, modo}`: exporta o restaura ANR1 v2 ([formato](#snapshot-binario-anr1-v2-14)) |
| GET | `/api/v1/sources/xml/characters[/{slug}]` | Sí | Claves de los documentos, o el XML de uno ([#13](#capa-xml-por-api-y-consultas-q1q6-13)) |
| POST/PUT/DELETE | `/api/v1/sources/xml/characters[/{slug}]` | Sí | Alta, edición de los seis campos documentales y borrado (Q6) |
| POST | `/api/v1/sources/xml/query` | Sí | Filas de la consulta Q1–Q6 pedida |
| GET | `/api/v1/sources/{json,csv,relational}/characters[/{slug}]` | Sí | Capas de solo lectura; cualquier escritura es `409 LAYER_READ_ONLY` |
| GET | `/api/v1/imports?page=1&size=25` | Sí | Importaciones, la más reciente primero, con `conservados_por_almacen` |
| POST | `/api/v1/characters/{slug}/restore-source` | Sí | `{campos}` → `{restaurados: {postgres, xml}, omitidos, personaje}` |
| POST | `/api/v1/persistence/run` | Sí | `202 {run_id, modo}`: verify, reconcile o rebuild ([#15](#mantenimiento-verify-reconcile-y-rebuild-15)) |
| GET | `/api/v1/persistence/run/{run_id}` | Sí | Estado y resultado de la ejecución |
| GET | `/openapi.json` | No | Esquema OpenAPI |
| GET | `/docs` | No | Documentación interactiva |

### Personajes, casas y usuarios

| Método | Ruta | Qué hace |
|---|---|---|
| GET | `/api/v1/characters?q=&house=&rol=&page=&size=` | Listado paginado; 25 por defecto y 100 como máximo |
| GET | `/api/v1/characters/{slug}` | Ficha completa con marcas de edición |
| POST | `/api/v1/characters` | Alta de personaje (`201`); `409 SLUG_ALREADY_EXISTS` si el slug existe |
| PATCH | `/api/v1/characters/{slug}` | Edita campos de fuente y los marca en `campos_editados` |
| DELETE | `/api/v1/characters/{slug}` | Baja lógica (lápida) |
| GET | `/api/v1/houses` | Casas con su recuento |
| POST | `/api/v1/auth/token` | Canjea usuario y contraseña por token, rol y scopes |
| GET/POST | `/api/v1/auth/users` | Lista o crea usuarios (permiso `admin`) |
| PATCH/DELETE | `/api/v1/auth/users/{usuario}` | Cambia contraseña, rol o estado; borra la cuenta (permiso `admin`) |
| POST | `/api/v1/auth/logout` | Cierra la sesión actual |
| DELETE | `/api/v1/auth/users/{usuario}/sessions` | Revoca todas las sesiones (admin) |

### Medios, subidas y capas

| Método | Ruta | Qué hace |
|---|---|---|
| PUT | `/api/v1/characters/{slug}/portrait` | Sube el retrato (binario JPEG o PNG) |
| PUT | `/api/v1/characters/{slug}/video` | Publica el vídeo de la sesión abierta |
| PUT | `/api/v1/characters/{slug}/location` | Escribe el lugar muggle |
| GET/DELETE | `/api/v1/characters/{slug}/media/{tipo}` | Sirve el medio con `Range`/`ETag` o lo borra |
| POST/GET/DELETE | `/api/v1/uploads[/{id}]` | Abre, consulta o descarta una subida reanudable |
| PUT | `/api/v1/uploads/{id}` | Añade un trozo en su desplazamiento |
| GET/PUT/DELETE | `/api/v1/sources/binary/characters[/{slug}]` | Vista de medios y cierre/borrado de una subida |
| GET | `/api/v1/sources/{json,csv,relational}/characters[/{slug}]` | Capas de solo lectura paginadas |

```bash
curl http://127.0.0.1:8000/health
curl -H "Authorization: Bearer <token>" \
  http://127.0.0.1:8000/api/v1/characters/harry-potter/trace
```

## CSV de personajes (#9)

Para evitar fórmulas en hojas de cálculo, la exportación antepone un apóstrofo
a textos que empiezan por `=`, `+`, `-` o `@`, incluso tras espacios, y a tabuladores
o saltos de línea iniciales. También protege un apóstrofo inicial y el texto literal
`\N`. La importación retira exactamente un prefijo cuando el resto cumple esa regla.
Así el viaje de ida y vuelta conserva los valores del anuario, incluido un apóstrofo
original. Los productores externos deben aplicar el mismo escape. Siguen vigentes
las reglas de normalización de cada campo. Importa las columnas como texto si usas
una hoja de cálculo y evita volver a guardar el CSV desde ella.

Contrato §4.3 · issue #9. Código: `app/models/csv.py`, `app/services/csv.py`,
`app/repositories/postgres.py` (bloque «CSV de personajes») y las rutas
`app/api/v1/routes/exports.py` y `imports.py`.

| Método | Ruta | Qué hace |
|---|---|---|
| GET | `/api/v1/exports/csv/characters` | Proyecta `personaje` en streaming: 23 columnas, UTF-8 sin BOM, coma, RFC 4180, `\N` para NULL y JSON para `alias`, `varita`, `ubicacion` y `campos_editados` |
| POST | `/api/v1/imports/csv?modo=merge` | Valida el fichero entero y lo carga: `empty` vacía antes, `merge` respeta `campos_editados` y `dry-run` revierte al terminar |

```bash
curl -H "Authorization: Bearer <token>" -OJ \
  http://127.0.0.1:8000/api/v1/exports/csv/characters
curl -X POST -H "Authorization: Bearer <token>" -H "Content-Type: text/csv" \
  --data-binary @anuario-2026-11-29.csv \
  "http://127.0.0.1:8000/api/v1/imports/csv?modo=dry-run"
```

El CSV no se guarda: se calcula en cada petición y se sirve con
`Content-Disposition: attachment; filename="anuario-AAAA-MM-DD.csv"`. Orden de columnas:
`id, slug, nombre, nombre_original, casa, rol, descripcion, vivo, alias, varita, ubicacion,
retrato_ref, video_ref, video_duracion_s, import_id, actualizado_en, row_hash, borrado_en,
campos_editados, potterdb_id, especie, genero, patronus`.

Reglas de la importación:

- Se valida **antes** de escribir: si una fila falla, la respuesta es `400 VALIDATION_ERROR`
  con el número de fila y no se escribe nada.
- `merge` empareja por `slug` y, si no hay, por `potterdb_id`. Los campos de fuente marcados
  en `campos_editados` conservan el valor local y su marca, y se cuentan en
  `conservados_por_edicion`. Una fila con el mismo `row_hash` cuenta como `sin_cambios`.
- `empty` vacía `personaje` (también las lápidas) antes de cargar el fichero entero.
- `dry-run` ejecuta la carga y revierte la transacción: el informe dice qué habría pasado.
- `import_id` lo pone el servidor y la importación se registra en `importacion`; el `id` del
  fichero se ignora porque lo asigna PostgreSQL. Las fechas del fichero se respetan para que
  la ida y vuelta sea fiel.
- `video_duracion_s` debe estar entre 1 y 60 y la ubicación dentro de rango: se valida antes
  de chocar con los `CHECK` de la tabla.

Errores: `409 PERSISTENCE_INCOMPLETE` si falta `DATABASE_URL`, `409 DB_INTEGRITY_ERROR` si
la fila rompe una restricción (casa inexistente, `potterdb_id` repetido) y `400
VALIDATION_ERROR` si el CSV no es UTF-8, no trae las 23 columnas o una celda no cuadra.

Pruebas: `tests/test_csv.py` (columnas, `\N`, JSON con coma, comilla y salto de línea, ida
nueva con el mismo `row_hash`, marcas, modos y filas inválidas), `tests/test_csv_api.py`
(401, 409 sin base, adjunto, `merge`, `dry-run` y fichero inválido) y
`tests/test_csv_repositorio.py` (recorrido en lotes, escritura y registro de la importación).

## Importación de PotterDB (#8)

```bash
curl -X POST http://127.0.0.1:8000/api/v1/imports -H "Authorization: Bearer $TOKEN"
# 202 {"import_id": "…"}
curl http://127.0.0.1:8000/api/v1/imports/… -H "Authorization: Bearer $TOKEN"
```

Contrato §4.2 · issue #8. Código: `app/services/potterdb.py` (descarga y evidencia),
`app/services/normalizador.py` (reglas de limpieza) y `app/services/importacion.py`
(orquestación). El trabajo corre en segundo plano con su propia conexión: la petición
responde `202 {import_id}` y el estado se consulta en `GET /imports/{id}`.

Reglas de la importación:

- Pagina `characters` con `page[size]=100`, tiempo límite de 10 s y **tres reintentos con
espera creciente**; si aun así falla, el informe queda en `error` y la transacción se
revierte sin filas a medias (`502 POTTERDB_UNAVAILABLE`).
- Cada página se guarda **tal cual llega** con su `sha256` y su fecha en
`data/raw/potterdb/<import_id>/pagina-0001.json`; el índice
`data/raw/potterdb/indice.json` apunta a la última copia de cada página. Nada se
sobrescribe: una página que cambia deja la versión anterior intacta.
- Solo se procesan las páginas cuya huella cambia; el índice se confirma **después** del
`commit`, así que una importación fallida no deja páginas marcadas como leídas.
- Normalización: `attributes.wands` (lista de textos como «11', Holly, phoenix
feather») se aplana a `varita`; la longitud se convierte de pulgadas a cm. Se acepta
el `attributes.wand` anidado antiguo. Nulos y cadenas vacías son NULL, alias sin vacíos
ni duplicados, NFC con trim y `vivo` derivado de `died` (vacío = desconocido). Se
descarta el personaje sin `id`, sin nombre o con una casa fuera del catálogo.
- Las listas tienen tope: **3 alias**, **5 familiares** y **3 puestos**. Se conservan los
primeros y el resto no se guarda. El límite se aplica al importar, al editar (POST, PATCH,
PUT y Q4) y en el XSD; la migración `012` recorta los alias ya guardados.
- `descripcion` no se lee de la fuente: es editorial (contrato §4.2.1) y el UPSERT no
la toca. La columna, la API y el CSV la conservan.
- `INSERT … ON CONFLICT (potterdb_id) DO UPDATE` con `CASE WHEN 'campo' = ANY(campos_editados)`
por columna de fuente: repetir la importación sin cambios informa 0 actualizaciones, y una
lápida (`borrado_en`) no se resucita.
- Una segunda importación simultánea se rechaza con `409 IMPORT_IN_PROGRESS`.

El informe (`importacion`) guarda fecha de inicio y fin, páginas, altas, actualizaciones,
conservados por edición, descartes, lápidas y duración.

Queda fuera de esta issue, por no ser el JSON de evidencia, la descarga del retrato a
`data/media` (capa de medios, §4.7). La regeneración del documento XML la hace la propia
importación cuando BaseX está configurado (ver [Carga de narrativa](#carga-de-narrativa)).

Pruebas: `tests/test_normalizador.py` (limpieza, NFC, alias, varita, casa, huella),
`tests/test_importador_potterdb.py` (paginación, evidencia, índice, reintentos y 502),
`tests/test_importacion_servicio.py` (lote, contadores, transacción y cerrojo) y
`tests/test_imports_api.py` (401, 409 sin base o en curso, 202, estado y 404).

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
como UUID; textos de una línea sin espacios en los extremos; reseña de 1 a 4000 caracteres; como
mucho 3 alias, 5 familiares y 3 puestos; alias sin duplicados (`xs:unique`); `control` obligatorio
con como mucho una marca por campo, y la marca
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
| `q1_casa`, `q2_buscar`, `q3_recuento`, `q4_modificar`, `q5_validar` | Catálogo de §4.4 ([#13](#capa-xml-por-api-y-consultas-q1q6-13)) |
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
6. Devuelve `vivo` con `vivo_de()`, la misma función que usa el normalizador: `false` si hay
   muerte y `null` (sin muerte registrada) si no. Nunca inventa `true`.

`ficha_desde_potterdb` traduce un recurso `character` de PotterDB (`born`, `died`,
`family_members`, `jobs`, `titles`, `alias_names`) con la limpieza de §4.2: NFC, trim, vacío a
NULL y listas sin duplicados, con la misma regla que el normalizador de la importación (#8).

#### Dentro de la importación

`POST /imports` también regenera los documentos cuando hay `BASEX_PASSWORD`. Después de
confirmar PostgreSQL, cada fila consolidada (alta, actualización o sin cambios; nunca una lápida)
carga su narrativa con el **slug local** y la **casa final de la fila**, que ya respeta su marca,
así que el documento cae en la colección correcta. `vivo` se proyecta desde la muerte del
documento: `false` si la hay; si no, solo se corrige un `false` que ya no tiene de dónde salir.
Un fallo de BaseX se registra en el log y no deshace la importación: `verify` lista el documento
que falte y `reconcile` lo crea ([#15](#mantenimiento-verify-reconcile-y-rebuild-15)). Las
páginas sin cambios no se reprocesan, igual que en PostgreSQL.

#### CLI

Carga páginas JSON:API ya guardadas como evidencia, sin llamar a PotterDB:

```bash
uv run python -m app.cli.narrativa ../data/raw/potterdb
```

Imprime `{paginas, alta, actualizacion, sin_cambios, descartes, movidos,
conservados_por_edicion, errores}`. Repetirla sin cambios da todo en `sin_cambios`. La colección
sale de la casa de PotterDB; dentro de la importación sale de la casa final de PostgreSQL.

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

## Capa XML por API y consultas Q1–Q6 (#13)

Contrato §3, §4.4 y §4.6 · issue #13. Código: `app/api/v1/routes/sources_xml.py`, los métodos
`crear`, `editar`, `retirar` y `consultar` de `app/services/xml.py` y el catálogo de
`app/repositories/basex.py`. Sin `BASEX_PASSWORD` todas estas rutas responden
`503 BASEX_UNAVAILABLE`.

### Rutas

| Método | Ruta | Qué hace |
|---|---|---|
| GET | `/sources/xml/characters` | `[{slug, coleccion, potterdb_id, ruta}]` de cada documento |
| GET | `/sources/xml/characters/{slug}` | El documento tal y como está en BaseX (`application/xml`, ruta en `X-Ruta`) |
| POST | `/sources/xml/characters` | `201`: crea la ficha de un personaje vivo que no la tiene |
| PUT | `/sources/xml/characters/{slug}` | Escribe los campos documentales enviados (PUT parcial) |
| DELETE | `/sources/xml/characters/{slug}` | `204`: Q6, borra el documento y comprueba que ya no está |
| POST | `/sources/xml/query` | `{query, variables}` → `{query, descripcion, variables, total, filas}` |

Solo se escriben los seis campos que el documento posee: `resena`, `nacimiento`, `muerte`,
`familia`, `puestos` y `titulos`. `nombre`, `alias`, `casa`, `slug`, `potterdb_id`, `control` y
el resto de claves copiadas devuelven `409 XML_FIELD_READ_ONLY`: la identidad y la casa se
cambian en `/characters`, que ya mueve el documento de colección. Una clave desconocida es
`400 VALIDATION_ERROR` y un documento que no valida el XSD, `422 XML_VALIDATION_FAILED` sin
guardar nada.

- **PUT** limpia los valores como la importación (NFC, trim, listas sin vacíos ni duplicados). Un
  texto vacío, `null` o una lista vacía retiran el campo. Cada campo de fuente escrito queda
  marcado en `control` en la misma actualización; la reseña no se marca porque siempre es local.
  Responde `{slug, coleccion, ruta, documento, vivo}` con el documento releído de BaseX.
- **POST** recibe `{slug, …campos}`. Necesita PostgreSQL (`409 PERSISTENCE_INCOMPLETE` si no
  hay `DATABASE_URL`) porque copia nombre, alias, casa y `potterdb_id` de la fila del personaje
  (`404` si no existe o está borrado). Si ya hay ficha, `409 SLUG_ALREADY_EXISTS`.
- **`vivo`** es la única excepción de §4.6: escribir la muerte la recalcula en PostgreSQL en la
  misma petición (`false` si hay muerte, `null` si no). Se actualiza la fila sin confirmar, se
  escribe BaseX y solo entonces se confirma; si BaseX falla o el XML no valida, la fila se revierte.
  Borrar una ficha devuelve `vivo` a `null`, con o sin muerte, porque el documento ya no
  existe. Sin PostgreSQL la escritura XML sigue funcionando y `verify` (#15) detecta el desfase.

```bash
curl -X PUT -H "Authorization: Bearer <token>" -H "Content-Type: application/json" \
  -d '{"resena": "El niño que vivió", "familia": ["James Potter", "Lily Potter"]}' \
  http://127.0.0.1:8000/api/v1/sources/xml/characters/harry-potter
```

### Catálogo Q1–Q6

El cliente nunca envía XQuery: manda el identificador y sus parámetros como texto, que es lo que
ya hace la pantalla Capas del escritorio. Las consultas son fijas en el repositorio y los valores
viajan como variables externas.

| Query | Variables | XQuery | Filas |
|---|---|---|---|
| Q1 | `casa` (`Gryffindor`, `gryffindor` o `sin-casa`) | predicado y orden sobre `collection('anuario/' \|\| $casa)` | `slug, nombre, nacimiento, muerte` |
| Q2 | `texto` | `contains(lower-case(nombre))` o `some $a in alias satisfies …` | `slug, nombre, casa, alias, coincide_en` |
| Q3 | — | `count(collection('anuario/' \|\| $c)/personaje)` por colección | `casa, total` (las cinco) |
| Q4 | `slug`, `campo`, `valor` | `copy … modify (replace value of node …)` + marca en `control` + `validate:xsd-report` + `db:put`, y relectura | `slug, coleccion, campo, valor, marcado` |
| Q5 | `slug` | `validate:xsd-report` del documento guardado | `slug, valido, errores` |
| Q6 | `slug` | `db:delete('anuario', $ruta)` y relectura | `slug, borrados, quedan` |

En Q4 las listas (`familia`, `puestos`, `titulos`) van como array JSON (`["James", "Lily"]`) o
separadas por `|`, y un valor vacío retira el campo. Q4 sobre `muerte` y Q6 recalculan `vivo`
igual que PUT y DELETE. El XSD viaja como variable en cada consulta porque BaseX corre en otro
contenedor y no tiene `/app/schemas/anuario.xsd`; el efecto es el mismo que
`validate:xsd(…, '/app/schemas/anuario.xsd')`.

`400 QUERY_NOT_ALLOWED` sin llegar a BaseX (T-19): identificador fuera del catálogo (incluida
cualquier XQuery), parámetro obligatorio ausente o vacío, o parámetros de más. Un campo de Q4 que
es clave copiada da `409 XML_FIELD_READ_ONLY`, y un slug sin ficha, `404 CHARACTER_NOT_FOUND`.

```bash
curl -X POST -H "Authorization: Bearer <token>" -H "Content-Type: application/json" \
  -d '{"query": "Q4", "variables": {"slug": "harry-potter", "campo": "resena", "valor": "Buscador"}}' \
  http://127.0.0.1:8000/api/v1/sources/xml/query
```

### Pruebas

- `tests/test_xml_consultas.py`: Q1–Q6 con el doble de BaseX, marcas, listas, XML inválido sin
  guardar, `vivo` y T-19 (ninguna consulta rechazada llega a BaseX).
- `tests/test_sources_xml_api.py`: rutas con la forma de las peticiones del escritorio,
  `XML_FIELD_READ_ONLY`, `503` sin BaseX, y confirmación o reversión de PostgreSQL.
- `tests/test_basex_integracion.py::test_catalogo_q1_q6_contra_basex_real`: el catálogo contra
  BaseX 11.9 real, incluida una recarga de PotterDB que no pisa la familia marcada ni la reseña.

Probado contra BaseX 11.9: la reseña escrita con Q4 sigue ahí después de parar y arrancar el
servidor (T-24).

## Mantenimiento: verify, reconcile y rebuild (#15)

Contrato §4.6 y §4.7 · issue #15. Código: `app/services/persistencia.py`,
`app/api/v1/routes/persistence.py` y `app/cli/persistencia.py`.

La API no propaga datos entre capas porque cada dato tiene un solo dueño. Lo que pasa por fuera
de ella (una edición en la consola de BaseX, un documento borrado, un fichero copiado a mano en
`data/media`) se revisa con una sola operación de tres modos:

```bash
curl -X POST -H "Authorization: Bearer <token>" -H "Content-Type: application/json" \
  -d '{"modo": "verify"}' http://127.0.0.1:8000/api/v1/persistence/run
# 202 {"run_id": "20261202T080000Z-1a2b3c", "modo": "verify"}
curl -H "Authorization: Bearer <token>" \
  http://127.0.0.1:8000/api/v1/persistence/run/20261202T080000Z-1a2b3c

uv run python -m app.cli.persistencia --verify      # o --reconcile, --rebuild
```

El trabajo corre en segundo plano con su propia conexión. `GET /persistence/run/{run_id}`
devuelve `{run_id, modo, estado, cliente, iniciado_en, terminado_en, informe, error}`, y el
mismo JSON queda en `data/persistence/<run_id>.json` como auditoría de quién lanzó qué y cuándo.
La CLI ejecuta el mismo código, imprime ese JSON y sale con 0 si no queda ninguna incidencia, 1
si queda alguna y 2 si falla. Sin PostgreSQL (los tres modos), o sin BaseX en verify y
reconcile, `POST` responde `409 PERSISTENCE_INCOMPLETE` antes de aceptar el run.

El informe trae `revisados` (personajes vivos y borrados, documentos, medios, ficheros y el
snapshot comprobado), `incidencias` (lo que sigue pendiente), `por_tipo`, `corregidas` (solo
reconcile) y `snapshot_id` (solo rebuild).

### verify

Informa y no corrige. Los personajes borrados no cuentan.

| Incidencia | Qué compara |
|---|---|
| `documento_ausente` | Fila viva sin documento en BaseX (T-14) |
| `coleccion_incorrecta` | El documento no está en la colección de la casa de su fila |
| `potterdb_distinto` | `potterdb_id` de la fila ≠ `potterdb-id` del documento |
| `documento_duplicado` / `documento_ilegible` | Mismo slug en dos colecciones / documento que no se puede leer |
| `documento_huerfano` | Documento sin fila viva (no hay fila o es una lápida) |
| `marca_en_dos_almacenes` | Un campo documental marcado también en `campos_editados` (§4.2.2) |
| `vivo_desfasado` | `vivo` no es `false` habiendo muerte, o es `false` sin ella |
| `medio_sin_fichero` / `medio_fuera_de_media` | Fila de `medio` sin fichero, o con una ruta que sale de `data/media` |
| `medio_sin_huella` / `medio_checksum_distinto` | Sin `sha256` o `bytes`, o el sha256 del fichero no coincide |
| `medio_huerfano` | Fichero de `data/media` sin fila (los temporales que empiezan por punto no cuentan) |
| `snapshot_corrupto` | El último snapshot ANR1 no pasa su CRC32 y su sha256 |
| `snapshot_medio_sin_registro` | Medio del último snapshot que ya no tiene fila |

La ruta de un medio puede ir relativa a `data/` (`media/harry-potter/retrato.jpg`) o a
`data/media`; en los dos casos se confina a `data/media`.

### reconcile

Primero hace lo mismo que verify, luego corrige solo lo que no adopta contenido y vuelve a
comparar para informar lo que queda:

- **`documento_ausente`**: crea el documento mínimo validado con el slug, `potterdb_id`,
  nombre y alias de la fila, en la colección de su casa y sin datos locales ni marcas. La
  narrativa llega con la siguiente importación.
- **`medio_sin_huella`**: rellena `sha256` y `bytes` del fichero presente; nunca sustituye una
  huella ya guardada.
- **`vivo_desfasado`**: recalcula la proyección desde la muerte del documento.

Nunca pisa un documento existente ni un campo marcado, no mueve documentos, no recrea un
personaje borrado (T-34) y no borra nada: los huérfanos se quedan en el informe para decidir con
la evidencia.

### rebuild

Comprueba que el maestro está completo (filas vivas y casas conocidas; si no,
`PERSISTENCE_INCOMPLETE`) y genera un snapshot ANR1 nuevo desde PostgreSQL, BaseX y `data/media`,
con su índice regenerado, y lo verifica. Con ANR1 v2 cada snapshot se escribe entero en un
fichero nuevo, así que no hay registros libres que compactar: el snapshot anterior se queda como
estaba. Nunca reescribe documentos ni filas.

### Pruebas

- `tests/test_persistencia.py`: cada incidencia de verify, reconcile sin pisar nada (documento
  existente intacto, lápida, huérfano), rebuild con y sin maestro, estado de los runs y CLI.
- `tests/test_persistence_api.py`: `202`, consulta del run, `409` sin configuración, `404` y `401`.
- `tests/test_persistencia_integracion.py` contra PostgreSQL 16 y BaseX 11.9 reales
  (`POSTGRES_TEST_URL` y `BASEX_TEST_URL`): T-14, T-34, T-35, huella de un medio y rebuild.
  Vacía `personaje` y `medio` y recrea la base `anuario`: no lo lances contra la de la demo.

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
| `xml/<casa>/<slug>.xml` | 2 · XML | Documentos de la colección `anuario` de BaseX |
| `media/<…>` | 3 · medio | Ficheros de `data/media`; se omiten con `incluir_medios: false` |

Las cuentas, sus credenciales y las sesiones se gestionan por instalación. Su exclusión evita
transportar hashes de contraseña y trasladar permisos o reactivar sesiones al recuperar datos.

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

### Carga en una instalación vacía

Con Compose usa el servicio `mantenimiento`. Entra con la cuenta propietaria de la base,
porque la de la API no puede ajustar las secuencias, y no arranca con los demás servicios:

```bash
docker compose run --rm mantenimiento python -m app.cli.cargar_snapshot <id>
docker compose run --rm mantenimiento python -m app.cli.cargar_snapshot <id> --aplicar
```

Sin Compose, ejecuta el CLI desde `backend/` con PostgreSQL migrado, BaseX, `DATA_DIR` y
una `DATABASE_URL` de la cuenta propietaria.
Mantén la instancia en mantenimiento durante la carga para impedir escrituras en las capas.

```bash
python -m app.cli.cargar_snapshot 20261127T080000Z-abcdef
python -m app.cli.cargar_snapshot /ruta/copia.anr --aplicar
```

Por defecto el comando verifica el fichero y devuelve su resumen. Con `--aplicar`, exige que
no haya personajes, documentos XML ni medios. Carga las tablas en el orden del manifiesto con
COPY y cabecera exacta, sustituye las casas sembradas y ajusta las secuencias en la misma
transacción. Contrasta dentro de PostgreSQL todas las filas cargadas con las del CSV, incluida
la columna `row_hash`, sin depender del orden físico ni de la zona horaria. Este campo conserva la huella histórica de los campos de
fuente y sigue identificando la última importación aunque haya ediciones locales. Los valores
originales sobrescritos por esas ediciones no se pueden reconstruir desde ANR1 v2.

BaseX valida los XML al guardarlos. Los medios se escriben en las rutas del almacén y sus
bytes se comparan con el SHA-256 del índice. Un fallo revierte PostgreSQL y elimina los
ficheros y documentos de la carga. Si se exportó con `incluir_medios: false`, la copia
contiene los metadatos de medios y la recuperación de sus ficheros requiere otra fuente.

### API

Todas las rutas de copias requieren permiso de administración.

| Método | Ruta | Respuesta |
|---|---|---|
| POST | `/api/v1/snapshots` | `202 {snapshot_id, modo}` para `export`, `verify` o `restore` |
| GET | `/api/v1/snapshots` | `{items: [...]}` de más nueva a más antigua |
| GET | `/api/v1/snapshots/{id}?modo=export\|verify\|restore` | Estado `en_curso`, `ok` o `error` |
| GET | `/api/v1/snapshots/{id}/file` | Descarga por bloques con `application/octet-stream` y `Content-Length` |

`verify` y `restore` requieren `snapshot_id`. El estado queda en
`data/anr1/<id>.<modo>.json` con el cliente, las fechas, el resumen o el código de error.

`GET /characters/{slug}/trace` usa el último snapshot para la capa `anr1`: presente si contiene el
XML o algún medio del personaje, con el sha256 del XML como checksum.

### Errores

| Código | HTTP | Cuándo |
|---|---|---|
| `BINARY_CORRUPTED` | 422 | Cabecera, índice o entrada que no cuadran; versión desconocida; snapshot truncado |
| `SNAPSHOT_NOT_FOUND` | 404 | Id con formato inválido o snapshot inexistente |
| `SNAPSHOT_IN_PROGRESS` | 409 | Ya hay una operación de copia en curso |

### Pruebas

`tests/test_anr1_formato.py`, `test_snapshots.py`, `test_snapshots_api.py` y
`test_cargar_snapshot.py`:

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

## Usuarios y contraseñas (app Java de escritorio)

Las cuentas usan PBKDF2-SHA256. Con la tabla vacía y sin clave inicial ni cuenta
protegida configurada, la API avisa y arranca sin crear cuentas. El rol `basico`
lee y edita fichas y medios. El rol `admin` también gestiona cuentas, importaciones,
persistencia y copias.

### Administrador protegido

`ADMIN_PROTEGIDO_USUARIO` (por defecto `director`) y `ADMIN_PROTEGIDO_PASSWORD` (mínimo 12
caracteres) definen una cuenta que el arranque crea o repara. Si ya está activa,
tiene rol administrador y la contraseña coincide, sus sesiones se conservan.
Varios procesos arrancando a la vez se turnan con un cerrojo consultivo.

- Sin contraseña no se crea y se avisa en el log (`admin_protegido_sin_password`); con una
  contraseña de menos de 12 caracteres la API no arranca (el error no muestra el valor).
- Si ya existía una cuenta normal con ese nombre no se convierte en silencio: se revocan sus
  sesiones, se pone la contraseña del `.env` y queda en el log
  (`admin_protegido_cuenta_existente_adoptada`).
- Si cambias el nombre en el `.env`, la anterior deja de estar protegida y se desactiva.
- Para cambiar la contraseña, edita el `.env` y reinicia la API.
- `PATCH` y `DELETE` sobre ella responden
  `403 USER_PROTECTED`, también si los pide la propia cuenta. `GET /auth/users` y los
  modelos de usuario incluyen `protegido`; `POST /auth/users` no admite ese campo (400).
- La migración `015` lo refuerza en PostgreSQL: un trigger rechaza UPDATE, DELETE, TRUNCATE
  e INSERT sobre la fila protegida, salvo en la transacción del arranque, que activa
  `set_config('anuario.admin_protegido', 'on', true)`.

| Código | HTTP | Cuándo |
|---|---|---|
| `USER_PROTECTED` | 403 | `PATCH` o `DELETE` sobre la cuenta protegida, también si la pide ella misma |

El anuario solo importa alumnado y profesorado: el importador asigna el rol con
`clasificar_rol` y descarta el resto. Las varitas se guardan como texto en `varitas`
(`Acebo, pluma de fénix, 27,9 cm; …`) y `varita` conserva la principal. Las fechas de
`nacimiento` y `muerte` se guardan en ISO con lugar y edad. `python -m app.cli.purga`
aplica esa limpieza a los datos existentes y crea cuentas `python -m app.cli.usuarios`.

## Clientes de línea de órdenes

| Comando | Qué hace |
|---|---|
| `python -m app.cli.roles --fuente data/raw/potterdb [--aplicar]` | Siembra el rol (`profesorado`, `alumnado`, `resto`) sin pisar ediciones manuales |
| `python -m app.cli.narrativa ../data/raw/potterdb` | Carga páginas JSON:API guardadas en BaseX |
| `python -m app.cli.persistencia --verify\|--reconcile\|--rebuild` | Revisa o repara la consistencia entre capas |
| `python -m app.cli.purga` | Aplica la limpieza de rol, varitas y fechas a los datos existentes |
| `python -m app.cli.usuarios --cambiar <nombre>` | Cambia la contraseña y revoca las sesiones |
