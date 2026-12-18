#!/usr/bin/env bash
# Genera los PNG de todos los diagramas .mmd. Necesita Node.js y Chrome, Edge o Chromium.
#   bash docs/uml/generar.sh
# Si el navegador no está en la ruta habitual: PUPPETEER_EXECUTABLE_PATH=/ruta/al/navegador
set -euo pipefail
cd "$(dirname "$0")"
if [ -z "${PUPPETEER_EXECUTABLE_PATH:-}" ]; then
  for n in "/c/Program Files/Google/Chrome/Application/chrome.exe" /usr/bin/google-chrome /usr/bin/chromium; do
    if [ -x "$n" ]; then export PUPPETEER_EXECUTABLE_PATH="$n"; break; fi
  done
fi
export PUPPETEER_SKIP_DOWNLOAD=1
for f in ${1:-*.mmd}; do
  npx -y @mermaid-js/mermaid-cli@11 -q -i "$f" -o "${f%.mmd}.png" -b white -s 2 -c mermaid.json
  echo "${f%.mmd}.png"
done
