-- 010 · El buscador solo mira nombres propios (contrato §4.3)
--
-- La fuente tiene fichas cuyo nombre es una descripción («Unidentified wizard who
-- congratulated Harry Potter»): aparecían al buscar «harry». f_nombre_propio() las
-- distingue y f_busqueda_nombre() devuelve vacío para ellas.
--
-- f_nombre_propio() es la misma definición de la 011. En una base ya creada esta
-- migración se aplica después de la 011, así que no puede dejar una versión anterior.

CREATE OR REPLACE FUNCTION f_nombre_propio(texto text)
RETURNS boolean
LANGUAGE sql
IMMUTABLE
PARALLEL SAFE
STRICT
AS $$
    WITH limpio AS (
        SELECT btrim(regexp_replace(texto, '\([^)]*\)', '', 'g')) AS t
    )
    SELECT substring(texto FROM '[[:alpha:]]') ~ '^[[:upper:]]'
       AND NOT EXISTS (
           SELECT 1
           FROM limpio, regexp_split_to_table(limpio.t, '\s+') AS palabra
           WHERE palabra ~ '^[[:lower:]]'
             AND lower(palabra) NOT IN (
                 'de', 'del', 'van', 'von', 'der', 'den', 'du', 'da', 'di',
                 'le', 'la', 'dos', 'ten', 'ter', 'al', 'bin', 'ibn', 'of'
             )
             AND NOT (
                 lower(palabra) = 'the'
                 AND regexp_count(limpio.t, '\S+') <= 4
             )
       )
$$;

CREATE OR REPLACE FUNCTION f_busqueda_nombre(texto text)
RETURNS text
LANGUAGE sql
IMMUTABLE
PARALLEL SAFE
STRICT
AS $$
    SELECT CASE WHEN public.f_nombre_propio(texto) THEN public.f_busqueda(texto) ELSE '' END
$$;

-- El índice de la 008 era sobre f_busqueda(nombre), que las consultas ya no usan.
DROP INDEX IF EXISTS personaje_busqueda_nombre_idx;
CREATE INDEX personaje_busqueda_nombre_idx
    ON personaje USING gin (public.f_busqueda_nombre(nombre) gin_trgm_ops);

COMMENT ON FUNCTION f_nombre_propio(text) IS
    'TRUE si el nombre es un nombre propio y no una descripción de la fuente (§4.3)';
COMMENT ON FUNCTION f_busqueda_nombre(text) IS
    'Forma canónica del nombre propio; vacío si es una descripción (contrato §4.3)';
