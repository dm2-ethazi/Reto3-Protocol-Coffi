#!/bin/sh
# Fija el usuario y la contraseña de BaseX desde BASEX_USER y BASEX_PASSWORD y
# arranca el servidor HTTP. La contraseña viaja como variable externa de XQuery,
# nunca concatenada en la consulta ni escrita en el log.
set -eu

: "${BASEX_PASSWORD:?Falta BASEX_PASSWORD en .env}"
BASEX_USER="${BASEX_USER:-admin}"

basex -b "u=${BASEX_USER}" -b "p=${BASEX_PASSWORD}" \
  "declare variable \$u external; declare variable \$p external;
   if (user:exists(\$u)) then user:password(\$u, \$p) else user:create(\$u, \$p, 'admin')" \
  >/dev/null

# BaseX 11 arranca su HTTP en 8080 por defecto; el contrato fija 8984 (-h).
exec basexhttp -h"${BASEX_HTTP_PORT:-8984}" "$@"
