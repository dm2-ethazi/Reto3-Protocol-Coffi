#!/usr/bin/env bash
# Despliega el relevo (relay/worker.js) en Cloudflare Workers por API, sin Node.
#
#   bash scripts/desplegar-relay.sh
#
# Necesita el token en $HOME/.cloudflare-token.txt con permiso
# «Account · Workers Scripts · Edit». Crea data/relay-key.txt (secreto compartido
# con el agente local) y data/relay-public.txt (URL pública del relevo).
set -euo pipefail
cd "$(dirname "$0")/.."

CUENTA="${CLOUDFLARE_ACCOUNT_ID:-09a546a854c32458a33d415de0b8a636}"
SCRIPT="${RELAY_SCRIPT:-coffi-relay}"
TOKEN_FILE="${CLOUDFLARE_TOKEN_FILE:-$HOME/.cloudflare-token.txt}"

if [ ! -f "$TOKEN_FILE" ]; then
  echo "ERROR: falta $TOKEN_FILE con el token de Cloudflare." >&2
  exit 1
fi
TOKEN="$(tr -d ' \r\n' < "$TOKEN_FILE")"

mkdir -p data
if [ ! -s data/relay-key.txt ]; then
  openssl rand -hex 24 > data/relay-key.txt
  echo "Clave del agente creada en data/relay-key.txt"
fi
CLAVE="$(tr -d ' \r\n' < data/relay-key.txt)"

cat > relay/metadata.json <<JSON
{
  "main_module": "worker.js",
  "compatibility_date": "2025-09-01",
  "bindings": [
    { "type": "durable_object_namespace", "name": "RELAY", "class_name": "Relay" }
  ],
  "migrations": {
    "new_tag": "v1",
    "new_sqlite_classes": ["Relay"]
  },
  "observability": { "enabled": true }
}
JSON

echo "Subiendo Worker $SCRIPT..."
SUBIDA="$(curl -sS -X PUT \
  "https://api.cloudflare.com/client/v4/accounts/$CUENTA/workers/scripts/$SCRIPT" \
  -H "Authorization: Bearer $TOKEN" \
  -F "metadata=@relay/metadata.json;type=application/json" \
  -F "worker.js=@relay/worker.js;type=application/javascript+module")"

if ! printf '%s' "$SUBIDA" | grep -q '"success": *true'; then
  echo "ERROR al desplegar:" >&2
  printf '%s\n' "$SUBIDA" >&2
  exit 1
fi
echo "Worker desplegado."

echo "Guardando el secreto del agente..."
SECRETO="$(printf '{"name":"AGENT_KEY","text":"%s","type":"secret_text"}' "$CLAVE")"
RESULTADO="$(curl -sS -X PUT \
  "https://api.cloudflare.com/client/v4/accounts/$CUENTA/workers/scripts/$SCRIPT/secrets" \
  -H "Authorization: Bearer $TOKEN" \
  -H 'Content-Type: application/json' \
  --data "$SECRETO")"
if ! printf '%s' "$RESULTADO" | grep -q '"success": *true'; then
  echo "ERROR al guardar el secreto:" >&2
  printf '%s\n' "$RESULTADO" >&2
  exit 1
fi
echo "Secreto guardado."

SUBDOMINIO="$(curl -sS \
  "https://api.cloudflare.com/client/v4/accounts/$CUENTA/workers/subdomain" \
  -H "Authorization: Bearer $TOKEN" | sed -n 's/.*"subdomain": *"\([^"]*\)".*/\1/p')"
if [ -z "$SUBDOMINIO" ]; then
  echo "ERROR: no se pudo leer el subdominio workers.dev." >&2
  exit 1
fi

printf 'https://%s.%s.workers.dev\n' "$SCRIPT" "$SUBDOMINIO" > data/relay-public.txt
echo "URL pública del relevo: $(cat data/relay-public.txt)"
