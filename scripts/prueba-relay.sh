#!/usr/bin/env bash
# Prueba de extremo a extremo del relevo: sube un vídeo en trozos de 5 MB por la
# URL pública, lo publica, lo descarga entero y comprueba el sha256, y lo borra.
#
#   bash scripts/prueba-relay.sh /tmp/grande.mp4 handsome-poltergeist
set -euo pipefail
cd "$(dirname "$0")/.."

FICHERO="${1:-/tmp/grande.mp4}"
SLUG="${2:-handsome-poltergeist}"
TOK="$(python -c "
import json
for line in open('.env', encoding='utf-8'):
    if line.startswith('API_TOKENS'):
        print(json.loads(line.split('=', 1)[1].strip())['desktop'])
        break
")"
PUB="$(cat data/relay-public.txt)/api/v1"
TOTAL="$(stat -c %s "$FICHERO")"
TROZO=5242880
DIR="$(mktemp -d)"
trap 'rm -rf "$DIR"' EXIT

echo "Fichero: $FICHERO ($TOTAL bytes)"
SID="$(curl -sS -m 60 -X POST "$PUB/uploads" \
  -H "Authorization: Bearer $TOK" -H 'Content-Type: application/json' \
  -d "{\"slug\":\"$SLUG\",\"tipo\":\"video\",\"bytes_total\":$TOTAL}" |
  python -c 'import sys, json; print(json.load(sys.stdin)["subida_id"])')"
echo "Sesión: $SID"

split -b "$TROZO" -d -a 4 "$FICHERO" "$DIR/trozo."
OFFSET=0
for PARTE in "$DIR"/trozo.*; do
  TAM="$(stat -c %s "$PARTE")"
  ESTADO="$(curl -sS -m 300 -o /dev/null -w '%{http_code}' -X PUT \
    "$PUB/uploads/$SID?offset=$OFFSET" \
    -H "Authorization: Bearer $TOK" -H 'Content-Type: application/octet-stream' \
    --data-binary "@$PARTE")"
  echo "  trozo offset=$OFFSET ($TAM bytes) -> HTTP $ESTADO"
  [ "$ESTADO" = "200" ] || exit 1
  OFFSET=$((OFFSET + TAM))
done

echo "Cerrando subida (transcodifica)..."
RESULTADO="$(curl -sS -m 300 -X PUT "$PUB/characters/$SLUG/video" \
  -H "Authorization: Bearer $TOK" -H 'Content-Type: application/json' \
  -d "{\"subida_id\":\"$SID\"}")"
echo "  $RESULTADO"
SHA_PUBLICADO="$(printf '%s' "$RESULTADO" | python -c 'import sys, json; print(json.load(sys.stdin)["sha256"])')"

echo "Descargando el vídeo por la URL pública..."
curl -sS -m 300 -o "$DIR/bajado.mp4" \
  -H "Authorization: Bearer $TOK" "$PUB/characters/$SLUG/media/video"
DESCARGADO="$(stat -c %s "$DIR/bajado.mp4")"
SHA_LOCAL="$(sha256sum "$DIR/bajado.mp4" | cut -d' ' -f1)"
echo "  descargado: $DESCARGADO bytes"
if [ "$SHA_LOCAL" = "$SHA_PUBLICADO" ]; then
  echo "  sha256 coincide: $SHA_LOCAL"
else
  echo "  ERROR: sha256 distinto ($SHA_LOCAL != $SHA_PUBLICADO)"
  exit 1
fi

echo "Limpiando el medio de prueba..."
curl -sS -m 60 -o /dev/null -w '  borrado -> HTTP %{http_code}\n' -X DELETE \
  "$PUB/sources/binary/characters/$SLUG?tipo=video" -H "Authorization: Bearer $TOK"
curl -sS -m 60 -H "Authorization: Bearer $TOK" "$PUB/sources/binary/characters" |
  python -c 'import sys, json; print("  medios restantes:", len(json.load(sys.stdin)))'
