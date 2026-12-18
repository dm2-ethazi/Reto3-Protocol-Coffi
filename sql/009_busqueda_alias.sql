-- 009 · Búsqueda por alias sin notas ni nombres prestados (contrato §4.3)
--
-- PotterDB anota los alias entre paréntesis: «Charlie (by family and friends)». La nota
-- no es parte del alias, así que se quita: se busca por «charlie», no por «family».
-- Otros alias son el nombre de otra persona, usado bajo disfraz o atribuido por error
-- («Harry Potter (under disguise of Polyjuice)» en Mundungus Fletcher): esos no
-- cuentan. Las notas «(by …)» dicen quién usa el apodo y nunca lo descartan.
--
-- Puede aplicarse después de la 011 en una base ya creada: no depende del orden.

CREATE OR REPLACE FUNCTION f_busqueda_alias(nombres text[])
RETURNS text
LANGUAGE sql
IMMUTABLE
PARALLEL SAFE
STRICT
AS $$
    SELECT coalesce(
        public.f_busqueda(
            string_agg(regexp_replace(a.alias, '\([^)]*\)', ' ', 'g'), ' ' ORDER BY a.orden)
        ),
        ''
    )
    FROM unnest(nombres) WITH ORDINALITY AS a(alias, orden)
    WHERE lower(a.alias) ~ '\(by '
       OR lower(a.alias) !~ '\([^)]*(disguis|polyjuice|impersonat|mistaken|while placed|false name|name (he|she) told)'
$$;

CREATE INDEX IF NOT EXISTS personaje_busqueda_alias_idx
    ON personaje USING gin (public.f_busqueda_alias(alias) gin_trgm_ops);

COMMENT ON FUNCTION f_busqueda_alias(text[]) IS
    'Alias en forma canónica, sin notas ni nombres prestados (contrato §4.3)';
