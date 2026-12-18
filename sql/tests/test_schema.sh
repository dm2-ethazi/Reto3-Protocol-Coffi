#!/usr/bin/env bash
# Prueba de integración del esquema (§5). Levanta postgres:16-alpine en un puerto libre,
# aplica las migraciones dos veces, carga fixtures, ejecuta Q1–Q5 y comprueba CHECK, FK e
# índices. No toca ninguna otra base ni deja contenedor al terminar.
#
#   bash sql/tests/test_schema.sh
#
set -euo pipefail

SQL_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
IMAGE="${PG_IMAGE:-postgres:16-alpine}"
CONTAINER="reto3-sql-test-$$"
DB_NAME="anuario_test"
DB_USER="anuario"
DB_PASS="clave_de_prueba"
FAILS=0
TMP_DIR="$(mktemp -d)"

free_port() {
    local py=""
    for candidato in python3 python; do
        if command -v "$candidato" >/dev/null 2>&1 \
            && "$candidato" -c 'import socket' >/dev/null 2>&1; then
            py="$candidato"
            break
        fi
    done
    if [ -n "$py" ]; then
        "$py" - <<'PY'
import socket
s = socket.socket()
s.bind(("127.0.0.1", 0))
print(s.getsockname()[1])
s.close()
PY
    else
        echo $(( (RANDOM % 2000) + 55000 ))
    fi
}

PORT="${PG_TEST_PORT:-$(free_port)}"
DATABASE_URL="postgresql://${DB_USER}:${DB_PASS}@127.0.0.1:${PORT}/${DB_NAME}"

cleanup() {
    docker rm -f -v "$CONTAINER" >/dev/null 2>&1 || true
    rm -rf "$TMP_DIR"
}
trap cleanup EXIT

check_eq() {
    local desc="$1" esperado="$2" real="$3"
    if [ "$esperado" = "$real" ]; then
        echo "✔ $desc"
    else
        echo "✖ $desc: esperado «$esperado», obtenido «$real»"
        FAILS=$((FAILS + 1))
    fi
}

check_contains() {
    local desc="$1" aguja="$2" pajar="$3"
    if printf '%s\n' "$pajar" | grep -qF -- "$aguja"; then
        echo "✔ $desc"
    else
        echo "✖ $desc: no aparece «$aguja» en:"
        printf '%s\n' "$pajar" | sed 's/^/    /'
        FAILS=$((FAILS + 1))
    fi
}

expect_sql_fail() {
    local desc="$1" sql="$2"
    if printf '%s\n' "$sql" | psql "$DATABASE_URL" -v ON_ERROR_STOP=1 -q >/dev/null 2>&1; then
        echo "✖ $desc: la sentencia no falló"
        FAILS=$((FAILS + 1))
    else
        echo "✔ $desc"
    fi
}

if ! command -v docker >/dev/null 2>&1; then
    echo "✖ Docker no está disponible." >&2
    exit 1
fi

# psql no hace falta en el equipo: un shim ejecuta el cliente dentro del contenedor.
cat > "$TMP_DIR/psql" <<EOF
#!/usr/bin/env bash
set -euo pipefail
sql_dir='$SQL_DIR'
args=()
for a in "\$@"; do
    case "\$a" in
        postgres://*|postgresql://*) continue ;;
        "\$sql_dir"/*) args+=("/repo/\${a#\$sql_dir/}") ;;
        *) args+=("\$a") ;;
    esac
done
export MSYS2_ARG_CONV_EXCL='*'
exec docker exec -i -e PGPASSWORD='$DB_PASS' '$CONTAINER' psql -U '$DB_USER' -d '$DB_NAME' "\${args[@]}"
EOF
chmod +x "$TMP_DIR/psql"
export PATH="$TMP_DIR:$PATH"

# El cliente corre dentro del contenedor: sql/ se monta en /repo para los -f.
if command -v cygpath >/dev/null 2>&1; then
    MOUNT_DIR="$(cygpath -w "$SQL_DIR")"
else
    MOUNT_DIR="$SQL_DIR"
fi

echo "→ PostgreSQL 16 en 127.0.0.1:$PORT (contenedor $CONTAINER)"
docker run -d --name "$CONTAINER" \
    -e POSTGRES_USER="$DB_USER" \
    -e POSTGRES_PASSWORD="$DB_PASS" \
    -e POSTGRES_DB="$DB_NAME" \
    -p "127.0.0.1:$PORT:5432" \
    -v "$MOUNT_DIR:/repo:ro" \
    "$IMAGE" >/dev/null

listo=0
for _ in $(seq 1 60); do
    if docker exec "$CONTAINER" pg_isready -U "$DB_USER" -d "$DB_NAME" >/dev/null 2>&1; then
        if psql "$DATABASE_URL" -tA -c "SELECT 1" >/dev/null 2>&1; then
            listo=1
            break
        fi
    fi
    sleep 1
done
if [ "$listo" -ne 1 ]; then
    echo "✖ PostgreSQL no respondió a tiempo. Últimas líneas:" >&2
    docker logs "$CONTAINER" 2>&1 | tail -20 >&2
    exit 1
fi
echo "✔ PostgreSQL listo: $(psql "$DATABASE_URL" -tA -c 'SHOW server_version')"

# ---------------------------------------------------------------------------
# 1. Migraciones: primera aplicación y segunda idempotente
# ---------------------------------------------------------------------------
echo
echo "== Migraciones =="
export DATABASE_URL
primera="$(bash "$SQL_DIR/apply.sh")"
printf '%s\n' "$primera" | sed 's/^/    /'
numeros="$(find "$SQL_DIR" -maxdepth 1 -name '[0-9][0-9][0-9]_*.sql' | wc -l | tr -d ' ')"
check_eq "se registran las $numeros migraciones" "$numeros" \
    "$(psql "$DATABASE_URL" -tA -c 'SELECT count(*) FROM migracion')"

fingerprint_sql="SELECT string_agg(x, '|' ORDER BY x) FROM (
    SELECT 'T:' || tablename AS x FROM pg_tables WHERE schemaname = 'public'
    UNION ALL
    SELECT 'I:' || indexname FROM pg_indexes WHERE schemaname = 'public'
    UNION ALL
    SELECT 'C:' || conname FROM pg_constraint c
      JOIN pg_namespace n ON n.oid = c.connamespace WHERE n.nspname = 'public'
) s;"
huella_1="$(psql "$DATABASE_URL" -tA -c "$fingerprint_sql")"

segunda="$(bash "$SQL_DIR/apply.sh")"
printf '%s\n' "$segunda" | sed 's/^/    /'
huella_2="$(psql "$DATABASE_URL" -tA -c "$fingerprint_sql")"
check_eq "la segunda pasada no aplica nada" "✔ 0 aplicada(s), $numeros ya estaban" \
    "$(printf '%s\n' "$segunda" | tail -1)"
check_eq "el esquema no cambia en la segunda pasada" "$huella_1" "$huella_2"
check_eq "siguen las $numeros migraciones registradas" "$numeros" \
    "$(psql "$DATABASE_URL" -tA -c 'SELECT count(*) FROM migracion')"

# ---------------------------------------------------------------------------
# 2. Fixtures
# ---------------------------------------------------------------------------
echo
echo "== Fixtures =="
psql "$DATABASE_URL" -v ON_ERROR_STOP=1 -q <<'SQL'
INSERT INTO importacion (id, iniciada_en, terminada_en, paginas, altas, actualizaciones,
                         conservados_por_edicion, descartes, lapsus, duracion_ms, estado)
VALUES ('00000000-0000-4000-8000-000000000001', now() - interval '2 minutes', now(),
        3, 3, 1, 1, 2, 1, 4200, 'completada');

INSERT INTO personaje (slug, nombre, nombre_original, casa, rol, descripcion, vivo, alias,
                       varita, ubicacion, retrato_ref, video_ref, video_duracion_s,
                       import_id, row_hash, campos_editados)
VALUES
 ('harry-potter', 'Harry Potter', 'Harry Potter', 'Gryffindor', 'Estudiante',
  'El niño que vivió', true,
  ARRAY['The Boy Who Lived', 'Harry'],
  ROW('Holly', 'Phoenix feather', 27.9)::tipo_varita,
  ROW(42.846718, -2.671635, 'Vitoria-Gasteiz')::tipo_ubicacion,
  'anr1:retrato:harry-potter', 'anr1:video:harry-potter', 60,
  '00000000-0000-4000-8000-000000000001', repeat('a', 64),
  '[{"campo": "rol", "autor": "desktop"}]'::jsonb),
 ('hermione-granger', 'Hermione Granger', NULL, 'Gryffindor', 'Estudiante',
  'La mejor de su curso', true,
  ARRAY['Hermione'],
  ROW('Vine', 'Dragon heartstring', 27.3)::tipo_varita,
  ROW(42.846718, -2.671635, 'Vitoria-Gasteiz')::tipo_ubicacion,
  'anr1:retrato:hermione-granger', NULL, NULL,
  '00000000-0000-4000-8000-000000000001', repeat('b', 64), '[]'::jsonb),
 ('luna-lovegood', 'Luna Lovegood', NULL, NULL, 'Estudiante',
  'Casa NULL: sin casa', NULL,
  '{}',
  NULL, NULL, NULL, NULL, NULL,
  '00000000-0000-4000-8000-000000000001', repeat('c', 64), '[]'::jsonb);

INSERT INTO medio (slug, tipo, mime, bytes, sha256, ancho, alto, duracion_s, origen)
VALUES ('harry-potter', 'retrato', 'image/jpeg', 51200, repeat('d', 64), 512, 512, NULL, 'galeria'),
       ('harry-potter', 'video', 'video/mp4', 2048000, repeat('e', 64), 720, 1280, 60, 'camara'),
       ('hermione-granger', 'retrato', 'image/png', 40960, repeat('f', 64), 256, 256, NULL, 'camara');
SQL
check_eq "3 personajes cargados" "3" "$(psql "$DATABASE_URL" -tA -c 'SELECT count(*) FROM personaje')"
check_eq "3 medios cargados" "3" "$(psql "$DATABASE_URL" -tA -c 'SELECT count(*) FROM medio')"

echo
echo "== Búsqueda (009 y 010) =="
sql_uno() { psql "$DATABASE_URL" -tA -c "$1"; }
check_eq "el nombre propio se normaliza" " harry potter " "$(sql_uno "SELECT f_busqueda_nombre('Harry Pótter')")"
check_eq "una descripción no es nombre" "" "$(sql_uno "SELECT f_busqueda_nombre('Wizard who met Harry')")"
check_eq "010 no deshace la regla «the» de la 011" "t" "$(sql_uno "SELECT f_nombre_propio('Beedle the Bard')")"
check_eq "alias sin la nota de quién lo usa" " harry " "$(sql_uno "SELECT f_busqueda_alias(ARRAY['Harry (by family)'])")"
check_eq "un alias prestado no cuenta" "" "$(sql_uno "SELECT f_busqueda_alias(ARRAY['Harry Potter (under disguise of Polyjuice)'])")"
check_eq "se encuentra por nombre" "harry-potter" "$(sql_uno "SELECT slug FROM personaje WHERE f_busqueda_nombre(nombre) LIKE '% harry%'")"
check_eq "se encuentra por alias" "harry-potter" "$(sql_uno "SELECT slug FROM personaje WHERE f_busqueda_alias(alias) LIKE '% boy%'")"
check_eq "ni el nombre falso que dio a otro" "" "$(sql_uno "SELECT f_busqueda_alias(ARRAY['Neville Longbottom (the name he told Stan)', 'Penelope Clearwater (false name)'])")"
check_eq "un nombre elegido sí cuenta" " lord voldemort " "$(sql_uno "SELECT f_busqueda_alias(ARRAY['Lord Voldemort (chosen name)'])")"
for indice in nombre alias; do
    check_eq "existe el índice de búsqueda por $indice" "1" \
        "$(sql_uno "SELECT count(*) FROM pg_indexes WHERE indexname = 'personaje_busqueda_${indice}_idx' AND indexdef LIKE '%f_busqueda_${indice}(%'")"
done

# ---------------------------------------------------------------------------
# 3. Índices: existencia, método y uso
# ---------------------------------------------------------------------------
echo
echo "== Índices =="
indices="$(psql "$DATABASE_URL" -tA -c "SELECT indexname FROM pg_indexes WHERE schemaname = 'public' AND tablename = 'personaje' ORDER BY 1")"
check_contains "existe el GIN de alias" "personaje_alias_gin" "$indices"
check_contains "existe el btree de casa" "personaje_casa_idx" "$indices"
check_contains "existe el índice de expresión del lugar" "personaje_ubicacion_lugar_idx" "$indices"
check_eq "el índice de alias es GIN" "gin" \
    "$(psql "$DATABASE_URL" -tA -c "SELECT a.amname FROM pg_class c JOIN pg_am a ON a.oid = c.relam WHERE c.relname = 'personaje_alias_gin'")"
check_eq "el slug es único" "1" \
    "$(psql "$DATABASE_URL" -tA -c "SELECT count(*) FROM pg_indexes WHERE tablename = 'personaje' AND indexname = 'personaje_slug_key'")"

EXPLAIN_DIR="$TMP_DIR/explain"
mkdir -p "$EXPLAIN_DIR"
version="$(psql "$DATABASE_URL" -tA -c 'SHOW server_version')"
{
    echo "Q1 · personajes de Vitoria-Gasteiz · PostgreSQL $version"
    echo "SET enable_seqscan = off;"
    psql "$DATABASE_URL" -v ON_ERROR_STOP=1 -q <<'SQL'
SET enable_seqscan = off;
EXPLAIN (ANALYZE, BUFFERS)
SELECT nombre, (ubicacion).nombre_lugar AS lugar, round((ubicacion).latitud, 4) AS latitud_redondeada
  FROM personaje
 WHERE (ubicacion).nombre_lugar = 'Vitoria-Gasteiz'
 ORDER BY nombre;
SQL
} | sed -e 's/[[:space:]]*$//' -e '${/^$/d;}' > "$EXPLAIN_DIR/q1_vitoria_gasteiz.txt"

{
    echo "Q2 · alias con contención (@>) · PostgreSQL $version"
    echo "SET enable_seqscan = off;"
    psql "$DATABASE_URL" -v ON_ERROR_STOP=1 -q <<'SQL'
SET enable_seqscan = off;
EXPLAIN (ANALYZE, BUFFERS)
SELECT slug, nombre, alias
  FROM personaje
 WHERE alias @> ARRAY['The Boy Who Lived']::text[]
 ORDER BY slug;
SQL
} | sed -e 's/[[:space:]]*$//' -e '${/^$/d;}' > "$EXPLAIN_DIR/q2_alias_gin.txt"

plan_q1="$(cat "$EXPLAIN_DIR/q1_vitoria_gasteiz.txt")"
plan_q2="$(cat "$EXPLAIN_DIR/q2_alias_gin.txt")"
check_contains "Q1 usa el índice de expresión" "personaje_ubicacion_lugar_idx" "$plan_q1"
check_contains "Q2 usa el índice GIN" "personaje_alias_gin" "$plan_q2"
if [ "${UPDATE_EXPLAIN:-0}" = "1" ]; then
    mkdir -p "$SQL_DIR/explain"
    cp "$EXPLAIN_DIR/q1_vitoria_gasteiz.txt" "$EXPLAIN_DIR/q2_alias_gin.txt" "$SQL_DIR/explain/"
    echo "    evidencia actualizada en $SQL_DIR/explain/"
else
    echo "    evidencia verificada; usa UPDATE_EXPLAIN=1 para regenerarla"
fi

# ---------------------------------------------------------------------------
# 4. Consultas Q1–Q5 (§5.2)
# ---------------------------------------------------------------------------
echo
echo "== Consultas =="
q1="$(psql "$DATABASE_URL" -v ON_ERROR_STOP=1 -qtA -f "$SQL_DIR/queries/01_vitoria_gasteiz.sql")"
check_eq "Q1 devuelve las dos filas de Vitoria-Gasteiz" "2" "$(printf '%s\n' "$q1" | wc -l | tr -d ' ')"
check_contains "Q1 proyecta nombre, lugar y latitud redondeada" \
    "Harry Potter|Vitoria-Gasteiz|42.8467" "$q1"

q2="$(psql "$DATABASE_URL" -v ON_ERROR_STOP=1 -qtA -f "$SQL_DIR/queries/02_alias_gin.sql")"
check_contains "Q2 encuentra a Harry por «The Boy Who Lived»" "harry-potter|Harry Potter|" "$q2"
check_eq "Q2 no devuelve a nadie más" "1" "$(printf '%s\n' "$q2" | wc -l | tr -d ' ')"

q3="$(psql "$DATABASE_URL" -v ON_ERROR_STOP=1 -qtA -f "$SQL_DIR/queries/03_ubicacion_exacta.sql")"
check_eq "Q3 iguala el compuesto completo" "2" "$(printf '%s\n' "$q3" | wc -l | tr -d ' ')"
check_contains "Q3 incluye a Hermione" "hermione-granger" "$q3"

q4="$(psql "$DATABASE_URL" -v ON_ERROR_STOP=1 -qtA \
    -v slug=hermione-granger -v lat=40.416775 -v lon=-3.703790 -v lugar=Madrid \
    -f "$SQL_DIR/queries/04_sustituir_ubicacion.sql")"
check_eq "Q4 sustituye y devuelve el lugar nuevo" "hermione-granger|Madrid" "$q4"
check_eq "Q4 deja la ubicación completa en la tabla" "40.416775|-3.703790|Madrid" \
    "$(psql "$DATABASE_URL" -tA -c "SELECT (ubicacion).latitud, (ubicacion).longitud, (ubicacion).nombre_lugar FROM personaje WHERE slug = 'hermione-granger'")"

q5="$(psql "$DATABASE_URL" -v ON_ERROR_STOP=1 -qtA \
    -v slug=hermione-granger -v lugar=Bilbao \
    -f "$SQL_DIR/queries/05_renombrar_lugar.sql")"
check_eq "Q5 cambia solo el lugar y conserva lat/lon" \
    "hermione-granger|40.416775|-3.703790|Bilbao" "$q5"
check_eq "Q1 ya solo encuentra un personaje en Vitoria-Gasteiz" "1" \
    "$(psql "$DATABASE_URL" -tA -c "SELECT count(*) FROM personaje WHERE (ubicacion).nombre_lugar = 'Vitoria-Gasteiz'")"

# ---------------------------------------------------------------------------
# 5. Integridad: CHECK y FK
# ---------------------------------------------------------------------------
echo
echo "== Integridad =="
base="INSERT INTO personaje (slug, nombre, row_hash) VALUES"
expect_sql_fail "latitud 200 rechazada por CHECK" \
    "$base ('lat-fuera', 'Latitud fuera', repeat('1', 64)); UPDATE personaje SET ubicacion = ROW(200, 0, 'X')::tipo_ubicacion WHERE slug = 'lat-fuera';"
expect_sql_fail "longitud 200 rechazada por CHECK" \
    "$base ('lon-fuera', 'Longitud fuera', repeat('2', 64)); UPDATE personaje SET ubicacion = ROW(0, 200, 'X')::tipo_ubicacion WHERE slug = 'lon-fuera';"
expect_sql_fail "ubicación sin nombre rechazada por CHECK" \
    "$base ('sin-lugar', 'Sin lugar', repeat('3', 64)); UPDATE personaje SET ubicacion = ROW(0, 0, '  ')::tipo_ubicacion WHERE slug = 'sin-lugar';"
expect_sql_fail "casa inexistente rechazada por FK" \
    "INSERT INTO personaje (slug, nombre, casa, row_hash) VALUES ('casa-mala', 'Casa mala', 'Durmstrang', repeat('4', 64));"
expect_sql_fail "slug con mayúsculas o espacios rechazado por CHECK" \
    "INSERT INTO personaje (slug, nombre, row_hash) VALUES ('Harry Potter', 'Slug malo', repeat('5', 64));"
expect_sql_fail "slug con guion final rechazado por CHECK" \
    "INSERT INTO personaje (slug, nombre, row_hash) VALUES ('harry-', 'Slug malo', repeat('6', 64));"
expect_sql_fail "duración de vídeo 61 rechazada por CHECK" \
    "INSERT INTO personaje (slug, nombre, video_duracion_s, row_hash) VALUES ('video-largo', 'Vídeo largo', 61, repeat('7', 64));"
expect_sql_fail "campos_editados no array rechazado por CHECK" \
    "INSERT INTO personaje (slug, nombre, row_hash, campos_editados) VALUES ('json-objeto', 'JSON objeto', repeat('8', 64), '{}'::jsonb);"
expect_sql_fail "import_id inexistente rechazado por FK" \
    "INSERT INTO personaje (slug, nombre, import_id, row_hash) VALUES ('import-malo', 'Import malo', '00000000-0000-4000-8000-0000000000ff', repeat('9', 64));"
expect_sql_fail "medio duplicado (slug, tipo) rechazado por UNIQUE" \
    "INSERT INTO medio (slug, tipo) VALUES ('harry-potter', 'retrato');"
expect_sql_fail "medio con tipo desconocido rechazado por CHECK" \
    "INSERT INTO medio (slug, tipo) VALUES ('harry-potter', 'audio');"
expect_sql_fail "medio de un slug inexistente rechazado por FK" \
    "INSERT INTO medio (slug, tipo) VALUES ('nadie', 'retrato');"

# ---------------------------------------------------------------------------
# 6. Administrador protegido (015)
# ---------------------------------------------------------------------------
echo
echo "== Administrador protegido =="
AJUSTE="SELECT set_config('anuario.admin_protegido', 'on', true);"
fila="INSERT INTO usuario (usuario, usuario_normalizado, password_hash, rol, protegido) VALUES"
psql "$DATABASE_URL" -v ON_ERROR_STOP=1 -q >/dev/null <<SQL
BEGIN;
$AJUSTE
$fila ('director', 'director', 'h', 'admin', true);
INSERT INTO usuario (usuario, usuario_normalizado, password_hash) VALUES ('ana', 'ana', 'h');
COMMIT;
SQL
psql "$DATABASE_URL" -v ON_ERROR_STOP=1 -q -f "$SQL_DIR/016_sesiones.sql"
psql "$DATABASE_URL" -v ON_ERROR_STOP=1 -q -c "INSERT INTO sesion (token_hash, usuario_id, caduca_en) SELECT repeat('a',64), id, now()+interval '1 hour' FROM usuario WHERE usuario='ana'"
expect_sql_fail "hash único" "INSERT INTO sesion SELECT * FROM sesion;"
check_eq "con el ajuste local se crea la cuenta protegida" "1" \
    "$(psql "$DATABASE_URL" -tA -c "SELECT count(*) FROM usuario WHERE protegido")"
expect_sql_fail "UPDATE de la cuenta protegida rechazado" \
    "UPDATE usuario SET rol = 'basico' WHERE usuario = 'director';"
expect_sql_fail "UPDATE de otra cuenta que la desmarca rechazado" \
    "UPDATE usuario SET protegido = false WHERE usuario = 'director';"
expect_sql_fail "DELETE de la cuenta protegida rechazado" \
    "DELETE FROM usuario WHERE usuario = 'director';"
expect_sql_fail "DELETE masivo que la incluye rechazado" \
    "DELETE FROM usuario;"
expect_sql_fail "TRUNCATE rechazado" "TRUNCATE usuario;"
expect_sql_fail "insertar otra cuenta protegida rechazado" \
    "$fila ('otro', 'otro', 'h', 'admin', true);"
expect_sql_fail "marcar una cuenta normal como protegida rechazado" \
    "UPDATE usuario SET protegido = true WHERE usuario = 'ana';"
expect_sql_fail "con el ajuste local solo hay una protegida (índice único)" \
    "BEGIN; $AJUSTE UPDATE usuario SET protegido = true WHERE usuario = 'ana'; COMMIT;"
psql "$DATABASE_URL" -v ON_ERROR_STOP=1 -q -c "UPDATE usuario SET rol = 'basico' WHERE usuario = 'ana'" >/dev/null
check_eq "una cuenta normal se edita sin ajuste" "basico" \
    "$(psql "$DATABASE_URL" -tA -c "SELECT rol FROM usuario WHERE usuario = 'ana'")"
check_eq "cambio de rol revoca sesiones" "0" "$(psql "$DATABASE_URL" -tA -c "SELECT count(*) FROM sesion")"
psql "$DATABASE_URL" -v ON_ERROR_STOP=1 -q >/dev/null <<SQL
BEGIN;
$AJUSTE
UPDATE usuario SET rol = 'basico' WHERE usuario = 'director';
UPDATE usuario SET rol = 'admin' WHERE usuario = 'director';
COMMIT;
SQL
check_eq "con el ajuste local el arranque puede reparar la cuenta" "admin" \
    "$(psql "$DATABASE_URL" -tA -c "SELECT rol FROM usuario WHERE usuario = 'director'")"
psql "$DATABASE_URL" -v ON_ERROR_STOP=1 -q >/dev/null <<SQL
BEGIN;
$AJUSTE
DELETE FROM usuario WHERE protegido;
COMMIT;
SQL
check_eq "con el ajuste local también se puede retirar la cuenta" "0" \
    "$(psql "$DATABASE_URL" -tA -c "SELECT count(*) FROM usuario WHERE protegido")"

# ---------------------------------------------------------------------------
# 7. Resumen
# ---------------------------------------------------------------------------
echo
if [ "$FAILS" -ne 0 ]; then
    echo "✖ $FAILS comprobación(es) fallida(s)"
    exit 1
fi
echo "✔ Todas las comprobaciones han pasado"
