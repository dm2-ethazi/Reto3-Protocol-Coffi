#!/usr/bin/env bash
# Comprueba los tokens de cliente contra la API local y la URL pública.
#
#   bash scripts/probar-token.sh              # los tres tokens de .env
#   bash scripts/probar-token.sh <token>      # uno concreto
#
# Ojo: Cloudflare devuelve 403 "Error 1010" si la petición no lleva User-Agent
# (algunos clientes HTTP crudos no lo mandan). Este script siempre manda uno.
set -euo pipefail
cd "$(dirname "$0")/.."

UA='coffi-token-check/1.0'
PUBLICA="$(cat data/relay-public.txt 2>/dev/null || true)"
LOCAL='http://127.0.0.1:8000'

probar() { # $1 base  $2 etiqueta de entorno  $3 token
  local base="$1" entorno="$2" token="$3" codigo cuerpo
  cuerpo="$(mktemp)"
  codigo="$(curl -sS -m 30 -o "$cuerpo" -w '%{http_code}' -A "$UA" \
    -H "Authorization: Bearer $token" -H 'Accept: application/json' \
    "$base/api/v1/characters" || echo 000)"
  case "$codigo" in
    200) printf '  %-7s 200  token válido\n' "$entorno" ;;
    401) printf '  %-7s 401  token rechazado (no coincide con API_TOKENS)\n' "$entorno" ;;
    403) printf '  %-7s 403  %s\n' "$entorno" "$(head -c 120 "$cuerpo")" ;;
    *)   printf '  %-7s %s  %s\n' "$entorno" "$codigo" "$(head -c 120 "$cuerpo")" ;;
  esac
  rm -f "$cuerpo"
}

if [ "$#" -ge 1 ]; then
  TOKENS=("$1")
  ETIQUETAS=('token')
else
  mapfile -t TOKENS < <(python -c "
import json
for line in open('.env', encoding='utf-8'):
    if line.startswith('API_TOKENS'):
        for nombre, valor in json.loads(line.split('=', 1)[1].strip()).items():
            print(valor)
        break
" | tr -d '\r')
  mapfile -t ETIQUETAS < <(python -c "
import json
for line in open('.env', encoding='utf-8'):
    if line.startswith('API_TOKENS'):
        for nombre in json.loads(line.split('=', 1)[1].strip()):
            print(nombre)
        break
" | tr -d '\r')
fi

for i in "${!TOKENS[@]}"; do
  echo "${ETIQUETAS[$i]}:"
  probar "$LOCAL" 'local' "${TOKENS[$i]}"
  if [ -n "$PUBLICA" ]; then
    probar "$PUBLICA" 'público' "${TOKENS[$i]}"
  else
    echo '  público sin URL: falta data/relay-public.txt'
  fi
done
