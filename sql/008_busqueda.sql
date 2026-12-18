-- 008 · Búsqueda por palabra y sin tildes (contrato §4.3)
--
-- El buscador comparaba `ILIKE '%texto%'` contra nombre, slug y alias: encontraba
-- «harry» dentro de cualquier palabra y no ordenaba por relevancia. Estas funciones
-- dan una forma canónica del texto (minúsculas, sin tildes, signos como separador y
-- espacios simples alrededor) para comparar palabra completa o prefijo de palabra.
-- Van marcadas IMMUTABLE porque solo dependen de su argumento; así se pueden indexar.

CREATE EXTENSION IF NOT EXISTS unaccent;
CREATE EXTENSION IF NOT EXISTS pg_trgm;

-- unaccent() es STABLE; este envoltorio fijo el diccionario y permite el índice.
CREATE OR REPLACE FUNCTION f_unaccent(texto text)
RETURNS text
LANGUAGE sql
IMMUTABLE
PARALLEL SAFE
STRICT
AS $$
    SELECT public.unaccent('public.unaccent', texto)
$$;

-- Forma de búsqueda: «  Harry James Potter » con un espacio a cada lado. El espacio
-- inicial permite `LIKE '% harry%'` como «palabra que empieza por harry», que es lo
-- que evita las coincidencias en mitad de otra palabra.
CREATE OR REPLACE FUNCTION f_busqueda(texto text)
RETURNS text
LANGUAGE sql
IMMUTABLE
PARALLEL SAFE
STRICT
AS $$
    SELECT ' ' || btrim(regexp_replace(lower(public.f_unaccent(texto)), '[^[:alnum:]]+', ' ', 'g')) || ' '
$$;

-- Índice trigrama: `LIKE '% …%'` no puede usar un B-tree, pero un GIN de trigramas
-- resuelve el filtro sin recorrer los 5 500 personajes.
CREATE INDEX IF NOT EXISTS personaje_busqueda_nombre_idx
    ON personaje USING gin (public.f_busqueda(nombre) gin_trgm_ops);

COMMENT ON FUNCTION f_busqueda(text) IS
    'Forma canónica para buscar por palabra o prefijo (contrato §4.3)';
