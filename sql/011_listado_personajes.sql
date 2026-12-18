-- 011 · El listado también excluye las fichas descriptivas (contrato §3, §4.3)
--
-- La 010 dejó las fichas descriptivas fuera del buscador, pero seguían en el listado:
-- «1980s Hogwarts Gobstones Tournament champion», «Weasley family chickens»… El
-- anuario lista personajes, no descripciones de la fuente.
--
-- Esta migración aplica f_nombre_propio() al listado y al conteo de /houses. Además
-- admite «the» en nombres de hasta cuatro palabras: así «Beedle the Bard», «Aaron the
-- Abhorrent» y otros 44 nombres propios no desaparecen, mientras que títulos largos
-- como «Defence Against the Dark Arts Professor» siguen fuera.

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

COMMENT ON FUNCTION f_nombre_propio(text) IS
    'TRUE si el nombre es un nombre propio y no una descripción de la fuente (§4.3)';

-- La expresión del índice depende de f_nombre_propio(): se recalcula entera.
REINDEX INDEX personaje_busqueda_nombre_idx;
