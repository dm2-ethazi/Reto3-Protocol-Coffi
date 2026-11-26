-- 006 · Identidad de fuente y campos de la v3.5 (contrato §5.1, §4.2.1)
-- Completa el esquema de #2: la tabla personaje pasa de 19 a 23 columnas con el
-- identificador de PotterDB y los tres campos operativos que la v3.4 no tenía, y la
-- tabla medio gana los cinco metadatos que exige servir ficheros con Range/ETag.
-- Idempotente: cada columna y cada restricción se comprueban antes de crearse.

ALTER TABLE personaje
    ADD COLUMN IF NOT EXISTS potterdb_id text,
    ADD COLUMN IF NOT EXISTS especie     text,
    ADD COLUMN IF NOT EXISTS genero      text,
    ADD COLUMN IF NOT EXISTS patronus    text;

ALTER TABLE medio
    ADD COLUMN IF NOT EXISTS estado  text,
    ADD COLUMN IF NOT EXISTS ruta    text,
    ADD COLUMN IF NOT EXISTS poster  text,
    ADD COLUMN IF NOT EXISTS codec   text,
    ADD COLUMN IF NOT EXISTS bitrate int;

-- potterdb_id es la identidad de la fuente: única y NULL para las filas creadas a mano.
-- La igualdad con NULL nunca empareja, así que el índice UNIQUE convive con las filas
-- heredadas que aún no se han adoptado (§4.2.1).
DO $$
BEGIN
    IF NOT EXISTS (
        SELECT 1
          FROM pg_constraint c
          JOIN pg_class t ON t.oid = c.conrelid
          JOIN pg_namespace n ON n.oid = t.relnamespace
         WHERE c.conname = 'personaje_potterdb_id_key'
           AND t.relname = 'personaje'
           AND n.nspname = current_schema()
    ) THEN
        ALTER TABLE personaje
            ADD CONSTRAINT personaje_potterdb_id_key UNIQUE (potterdb_id);
    END IF;

    IF NOT EXISTS (
        SELECT 1
          FROM pg_constraint c
          JOIN pg_class t ON t.oid = c.conrelid
          JOIN pg_namespace n ON n.oid = t.relnamespace
         WHERE c.conname = 'personaje_potterdb_id_no_vacio'
           AND t.relname = 'personaje'
           AND n.nspname = current_schema()
    ) THEN
        ALTER TABLE personaje
            ADD CONSTRAINT personaje_potterdb_id_no_vacio
            CHECK (potterdb_id IS NULL OR btrim(potterdb_id) <> '');
    END IF;

    IF NOT EXISTS (
        SELECT 1
          FROM pg_constraint c
          JOIN pg_class t ON t.oid = c.conrelid
          JOIN pg_namespace n ON n.oid = t.relnamespace
         WHERE c.conname = 'medio_bitrate_positivo'
           AND t.relname = 'medio'
           AND n.nspname = current_schema()
    ) THEN
        ALTER TABLE medio
            ADD CONSTRAINT medio_bitrate_positivo
            CHECK (bitrate IS NULL OR bitrate > 0);
    END IF;
END
$$;
