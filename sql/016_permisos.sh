#!/usr/bin/env bash
# Solo el migrador de Compose dispone de ambas credenciales. Permite rotar la de API.
set -euo pipefail
bash "$(dirname "$0")/apply.sh"
psql "$DATABASE_URL" -X -v ON_ERROR_STOP=1 -q --single-transaction -f - <<'SQL'
\getenv clave API_DB_PASSWORD
DO $$
BEGIN
    IF NOT EXISTS (SELECT FROM pg_roles WHERE rolname='coffi_api') THEN
        CREATE ROLE coffi_api LOGIN;
    ELSIF EXISTS (SELECT FROM pg_roles WHERE rolname='coffi_api'
                  AND (rolsuper OR rolcreaterole OR rolcreatedb OR rolreplication OR rolbypassrls))
       OR EXISTS (SELECT FROM pg_auth_members WHERE member='coffi_api'::regrole) THEN
        RAISE EXCEPTION 'El rol coffi_api ya tiene privilegios adicionales';
    END IF;
END $$;
ALTER ROLE coffi_api LOGIN PASSWORD :'clave';
REVOKE CREATE ON SCHEMA public FROM PUBLIC;
REVOKE CREATE ON SCHEMA public FROM coffi_api;
GRANT USAGE ON SCHEMA public TO coffi_api;
GRANT SELECT ON casa TO coffi_api;
GRANT SELECT, INSERT, UPDATE, DELETE ON personaje, importacion, medio, usuario TO coffi_api;
GRANT SELECT, INSERT, DELETE ON sesion TO coffi_api;
GRANT USAGE ON ALL SEQUENCES IN SCHEMA public TO coffi_api;
SQL
