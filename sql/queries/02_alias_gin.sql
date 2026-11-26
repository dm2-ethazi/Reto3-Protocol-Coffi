-- Q2 · Alias como conjunto: contención resuelta por el índice GIN personaje_alias_gin.
SELECT slug,
       nombre,
       alias
  FROM personaje
 WHERE alias @> ARRAY['The Boy Who Lived']::text[]
 ORDER BY slug;
