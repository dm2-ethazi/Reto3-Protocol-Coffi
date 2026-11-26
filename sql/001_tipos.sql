-- 001 · Tipos compuestos del mecanismo objeto-relacional (contrato §5.1)
-- Idempotente: CREATE TYPE no admite IF NOT EXISTS, así que se comprueba el catálogo.
-- Los typmod de un tipo compuesto no se conservan en PostgreSQL: numeric(9,6) y
-- varchar(100) documentan la intención y el rango se garantiza con el CHECK de la tabla.

DO $$
BEGIN
    IF NOT EXISTS (
        SELECT 1
          FROM pg_type t
          JOIN pg_namespace n ON n.oid = t.typnamespace
         WHERE t.typname = 'tipo_ubicacion'
           AND n.nspname = current_schema()
    ) THEN
        CREATE TYPE tipo_ubicacion AS (
            latitud      numeric(9, 6),
            longitud     numeric(9, 6),
            nombre_lugar varchar(100)
        );
    END IF;
END
$$;

DO $$
BEGIN
    IF NOT EXISTS (
        SELECT 1
          FROM pg_type t
          JOIN pg_namespace n ON n.oid = t.typnamespace
         WHERE t.typname = 'tipo_varita'
           AND n.nspname = current_schema()
    ) THEN
        CREATE TYPE tipo_varita AS (
            madera      varchar(60),
            nucleo      varchar(60),
            longitud_cm numeric(4, 1)
        );
    END IF;
END
$$;
