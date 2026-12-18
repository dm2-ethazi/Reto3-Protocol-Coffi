#!/usr/bin/env bash
# Aplica las migraciones de sql/ en orden, una transacción por fichero, y las registra
# en la tabla `migracion`. Es idempotente: salta las ya aplicadas y falla si su checksum
# ha cambiado. Uso:
#
#   DATABASE_URL=postgresql://usuario:clave@127.0.0.1:5432/anuario bash sql/apply.sh
#
set -euo pipefail

SQL_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
DATABASE_URL="${DATABASE_URL:?define DATABASE_URL, p. ej. postgresql://usuario:clave@127.0.0.1:5432/anuario}"

hash_file() {
    if command -v sha256sum >/dev/null 2>&1; then
        sha256sum "$1" | awk '{print $1}'
    elif command -v shasum >/dev/null 2>&1; then
        shasum -a 256 "$1" | awk '{print $1}'
    else
        echo "✖ Hace falta sha256sum o shasum para calcular los checksums." >&2
        exit 1
    fi
}

# Registro de migraciones. Se crea antes de leer nada para poder arrancar sobre una base vacía.
psql "$DATABASE_URL" -v ON_ERROR_STOP=1 -q <<'SQL'
CREATE TABLE IF NOT EXISTS migracion (
    version    text PRIMARY KEY,
    nombre     text NOT NULL,
    checksum   text NOT NULL,
    aplicada_en timestamptz NOT NULL DEFAULT now()
);
SQL

shopt -s nullglob
migraciones=("$SQL_DIR"/[0-9][0-9][0-9]_*.sql)
shopt -u nullglob

if [ "${#migraciones[@]}" -eq 0 ]; then
    echo "✖ No hay migraciones en $SQL_DIR" >&2
    exit 1
fi

aplicadas=0
saltadas=0

for fichero in "${migraciones[@]}"; do
    nombre="$(basename "$fichero")"
    version="${nombre%%_*}"
    checksum="$(hash_file "$fichero")"

    registrada="$(psql "$DATABASE_URL" -v ON_ERROR_STOP=1 -tA \
        -c "SELECT checksum FROM migracion WHERE version = '$version'")"

    if [ -n "$registrada" ]; then
        if [ "$registrada" != "$checksum" ]; then
            echo "✖ $nombre cambió después de aplicarse." >&2
            echo "  registrada: $registrada" >&2
            echo "  actual:     $checksum" >&2
            echo "  Crea una migración nueva en vez de editar una ya aplicada." >&2
            exit 1
        fi
        echo "· $nombre ya aplicada"
        saltadas=$((saltadas + 1))
        continue
    fi

    echo "→ $nombre"
    {
        printf "INSERT INTO migracion (version, nombre, checksum) VALUES ('%s', '%s', '%s');\n" \
            "$version" "$nombre" "$checksum"
        cat "$fichero"
    } | psql "$DATABASE_URL" -v ON_ERROR_STOP=1 -q --single-transaction -f -
    aplicadas=$((aplicadas + 1))
done

echo "✔ $aplicadas aplicada(s), $saltadas ya estaban"
