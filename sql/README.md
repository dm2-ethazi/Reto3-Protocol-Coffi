# PostgreSQL objeto-relacional · §5 del contrato

PostgreSQL es la verdad operativa del anuario. No hay ORM: esquema, tipos compuestos, `TEXT[]`
e índices viven en SQL explícito y se aplican con migraciones numeradas.

## Orden de las migraciones

| Fichero | Contenido |
|---|---|
| `001_tipos.sql` | `tipo_ubicacion`, `tipo_varita` |
| `002_casas.sql` | `casa` + semilla de las cuatro casas |
| `003_importacion.sql` | `importacion` (informe de cada pasada de PotterDB) |
| `004_personaje.sql` | `personaje`, CHECK del compuesto y del slug, índices |
| `005_medio.sql` | `medio` (metadatos de ANR1) |
| `006_potterdb_identidad.sql` | `personaje.potterdb_id` UNIQUE, `especie`, `genero`, `patronus`; `estado`, `ruta`, `poster`, `codec` y `bitrate` en `medio` (§4.2.1, §5.1) |
| `007_importacion_cerrojo.sql` | un solo `en_curso` en `importacion` (escritor único) |
| `008_busqueda.sql` | `f_busqueda()` y su índice trigrama |
| `009_busqueda_alias.sql` | `f_busqueda_alias()`: alias sin notas ni nombres prestados |
| `010_busqueda_nombre_propio.sql` | `f_nombre_propio()` y `f_busqueda_nombre()` |
| `011_listado_personajes.sql` | el listado y `/houses` usan `f_nombre_propio()`; admite «the» en nombres cortos |
| `012_topes_listas.sql` | recorta `alias` a tres; familia (5) y puestos (3) se ajustan en BaseX |
| `013_anuario_usuarios.sql` | añade `personaje.varitas` (texto con todas las varitas) y la tabla `usuario` (contraseña PBKDF2, token fijo, rol admin/basico) |
| `014_importacion_conservados_almacen.sql` | `importacion.conservados_relational` y `conservados_xml`: desglose de `conservados_por_edicion` (§4.2.2) |
| `015_admin_protegido.sql` | `usuario.protegido`, índice único parcial (como mucho una) y triggers que rechazan UPDATE, DELETE, TRUNCATE e INSERT sobre la cuenta protegida salvo con el ajuste local `anuario.admin_protegido = 'on'` que solo pone el arranque de la API |

El issue pide «`001_tipos` … `004_casas`», pero `personaje.import_id` tiene FK a `importacion` y
`medio.slug` a `personaje.slug`: el orden lo manda la dependencia, no la numeración del enunciado.
Se aplican en orden lexicográfico y cada una se registra en `migracion` (`version`, `nombre`,
`checksum`, `aplicada_en`). `apply.sh` crea esa tabla si falta.

Las migraciones son idempotentes por dos caminos: el registro de `migracion` evita repetirlas y el
DDL usa `IF NOT EXISTS` / comprobación en `pg_type`, de modo que aplicarlas sobre una base ya
migrada no cambia nada.

## Cómo aplicar

Con un cliente `psql` en el equipo:

```bash
DATABASE_URL=postgresql://anuario:clave@127.0.0.1:5432/anuario bash sql/apply.sh
```

### Mantenimiento de las listas del XML

`familia` admite cinco miembros, `puestos` tres y `alias` tres. El importador y los
modelos ya cortan al escribir. Para recortar los documentos que ya existen, esta XQuery
borra los nodos que sobran y los contenedores que quedan vacíos:

```xquery
for $p in collection('anuario')/personaje[
  count(alias) > 3 or count(familia/miembro) > 5 or count(puestos/puesto) > 3
]
return copy $c := $p
modify (
  delete node $c/alias[position() > 3],
  delete node $c/familia/miembro[position() > 5],
  delete node $c/puestos/puesto[position() > 3],
  delete node $c/familia[empty(miembro)],
  delete node $c/puestos[empty(puesto)]
)
return db:put('anuario', $c, db:path($p))
```

Cada fichero se ejecuta con `--single-transaction`: la migración y su fila en `migracion` entran
juntas o no entran. La segunda pasada imprime `ya aplicada` y no aplica nada. Si el checksum de una
migración ya registrada no coincide, el script falla y pide una migración nueva en vez de editar la
historia.

Equivalente con Docker, sin instalar `psql` (la imagen oficial trae `bash` y `psql`):

```bash
docker network create anuario-net

docker run -d --name anuario-pg --network anuario-net \
  -e POSTGRES_PASSWORD=clave -e POSTGRES_DB=anuario postgres:16-alpine

docker run --rm --network anuario-net \
  -v "$PWD/sql:/repo:ro" \
  -e DATABASE_URL=postgresql://postgres:clave@anuario-pg:5432/anuario \
  postgres:16-alpine bash /repo/apply.sh

# limpieza
docker rm -f anuario-pg && docker network rm anuario-net
```

## Volumen de un arranque anterior

PostgreSQL solo lee `POSTGRES_PASSWORD` al crear el volumen. Si `pgdata` es de un arranque
anterior con otra contraseña, `migrator` termina con `password authentication failed` y la API
no llega a arrancar. Hay dos salidas:

- poner en `.env` la misma contraseña con la que se creó el volumen, o
- borrar los volúmenes y empezar de cero: `docker compose down -v`. **Se pierden los datos** de
  PostgreSQL y BaseX; después hay que volver a importar.

Si el proyecto se levantó con `-p`, hay que repetirlo en el `down`.

## Cómo probar

```bash
bash sql/tests/test_schema.sh
```

El script levanta `postgres:16-alpine` en un puerto libre (no toca otras bases), aplica las
migraciones dos veces, carga fixtures, ejecuta Q1–Q5 con aserciones y comprueba CHECK, FK, UNIQUE e
índices. Al terminar elimina el contenedor y su volumen; sale con código distinto de 0 si algo falla.
Si el equipo no tiene `psql`, el propio test crea un shim que ejecuta el cliente dentro del
contenedor, así que `apply.sh` se prueba tal cual se usa.

Comprueba, entre otras cosas:

- la segunda pasada registra `0 aplicada(s)` y el esquema (tablas, índices y restricciones) no cambia;
- `latitud = 200` y `longitud = 200` fallan por CHECK, igual que un `nombre_lugar` vacío;
- casa inexistente e `import_id` inexistente fallan por FK; `slug` con mayúsculas o guion final
  falla por CHECK; `video_duracion_s = 61` y `campos_editados` no array fallan por CHECK;
- el GIN de alias y el índice de expresión del lugar existen y se usan (EXPLAIN con
  `enable_seqscan = off`);
- Q1–Q5 devuelven lo que dice §5.2, incluida la recomposición de lat/lon en Q5.
- la cuenta protegida de `usuario` (015) rechaza UPDATE, DELETE, TRUNCATE e INSERT directos, solo admite una, y solo se toca con el ajuste local del arranque.

## Consultas

| Fichero | §5.2 | Mecanismo |
|---|---|---|
| `queries/01_vitoria_gasteiz.sql` | Q1 | proyecta `(ubicacion).nombre_lugar` y filtra por el índice de expresión |
| `queries/02_alias_gin.sql` | Q2 | `alias @> ARRAY[...]`, contención con GIN |
| `queries/03_ubicacion_exacta.sql` | Q3 | `ubicacion = ROW(...)::tipo_ubicacion` |
| `queries/04_sustituir_ubicacion.sql` | Q4 | sustituye el compuesto y devuelve el lugar (ruta de Android) |
| `queries/05_renombrar_lugar.sql` | Q5 | recompone el compuesto conservando latitud y longitud |

Q4 y Q5 reciben variables de `psql` (`-v slug=… -v lat=… -v lon=… -v lugar=…`); el resto lleva el
valor del contrato fijo para que se puedan lanzar sin parámetros.

## Decisiones

**23 columnas.** §5.1 y el issue de #2 hablan de 18 columnas, pero §4.2.2 exige
`campos_editados` para registrar qué campos tocó cada cliente. La `004` implementó 19 —`id`, `slug`,
`nombre`, `nombre_original`, `casa`, `rol`, `descripcion`, `vivo`, `alias`, `varita`, `ubicacion`,
`retrato_ref`, `video_ref`, `video_duracion_s`, `import_id`, `actualizado_en`, `row_hash`,
`borrado_en` y `campos_editados`— y la v3.5 fija **23**: la `006` añade `potterdb_id` (UNIQUE, la
identidad de la fuente y lo que sobrevive a un cambio de slug), `especie`, `genero` y `patronus`.
Son 23 y no 18 porque el contrato creció, no porque el esquema se haya inventado columnas.

**«Sin casa» es `casa NULL`.** No hay fila comodín en `casa`: el filtro por casa excluye a los
personajes sin casa, como pide §4.2. La FK es `ON UPDATE CASCADE ON DELETE RESTRICT` para que no se
pueda borrar una casa con personajes.

**Tipos compuestos.** `tipo_ubicacion` se usa como valor del personaje, no como entidad: viaja en la
fila y no necesita JOIN. PostgreSQL no conserva los typmod (`numeric(9,6)`, `varchar(100)`) dentro
de un tipo compuesto, así que el rango real lo garantiza `personaje_ubicacion_completa`: si
`ubicacion` no es NULL, latitud en [-90, 90], longitud en [-180, 180], y `nombre_lugar` no nulo ni
vacío. Una ubicación a medias (latitud sin longitud) también se rechaza. Las filas sin GPS no se
ven afectadas porque el CHECK empieza por `ubicacion IS NULL`.

**Índices.** GIN sobre `alias` para la contención de Q2; B-tree sobre `casa`, el filtro más
frecuente; índice de expresión sobre `(ubicacion).nombre_lugar` para Q1 (proyectar un atributo del
compuesto no obliga a JOIN, pero filtrarlo sí necesita índice). `slug` es `UNIQUE` por la clave
natural y `medio` tiene `UNIQUE (slug, tipo)`: un retrato y un vídeo por personaje.

**Refuerzos de integridad no citados literalmente.** Los contadores de `importacion` no pueden ser
negativos; `estado` es `text NOT NULL DEFAULT 'en_curso'` (el contrato no fija su dominio y no se
inventa un CHECK); `alias` no admite cadenas vacías; en `medio`, `bytes`/`ancho`/`alto` no son
negativos y `duracion_s` comparte el límite 1–60 del vídeo. Todo ello es aditivo y no cambia el
contrato.

**`row_hash` y `sha256` quedan como `text NOT NULL`** (el sha256 de `medio`, opcional): el algoritmo
lo fija el importador (#8), no el esquema, y un CHECK de 64 hex lo ataría antes de tiempo.

**`medio` no guarda offset ni CRC**: eso vive en el índice de ANR1 (§5.1), para no duplicarlo.

## Evidencia de EXPLAIN

Generada por `sql/tests/test_schema.sh` contra PostgreSQL 16.15 con `enable_seqscan = off` (la tabla
de prueba tiene tres filas; sin ese ajuste el planificador prefiere un seq scan, que no demuestra
nada sobre los índices). Los planes completos están en `explain/`.

El test valida los planes en un directorio temporal y no reescribe la evidencia en cada ejecución.
Para regenerarla a propósito: `UPDATE_EXPLAIN=1 bash sql/tests/test_schema.sh`.

`explain/q1_vitoria_gasteiz.txt` — Q1 usa el índice de expresión:

```
->  Index Scan using personaje_ubicacion_lugar_idx on personaje
      Index Cond: (((ubicacion).nombre_lugar)::text = 'Vitoria-Gasteiz'::text)
      Buffers: shared hit=2
Execution Time: 0.065 ms
```

`explain/q2_alias_gin.txt` — Q2 resuelve la contención con el GIN:

```
->  Bitmap Heap Scan on personaje
      Recheck Cond: (alias @> '{"The Boy Who Lived"}'::text[])
      ->  Bitmap Index Scan on personaje_alias_gin
            Index Cond: (alias @> '{"The Boy Who Lived"}'::text[])
Execution Time: 0.055 ms
```

## Fuera de alcance

Este apartado entrega solo esquema, migraciones y consultas. El repositorio Python (#6) y las rutas
de la API (#1) consumen este esquema, pero no se implementan aquí.

Las consultas de `queries/` reciben variables de `psql`; el repositorio (#6) repite su SQL con
parámetros de `psycopg` (`%s`) en `backend/app/repositories/postgres.py`, que es la versión que usa
la API. Las dos copias existen a propósito: `queries/` es la evidencia de §5.2 que se lanza a mano y
con su EXPLAIN, y el repositorio es el código que corre en producción.
