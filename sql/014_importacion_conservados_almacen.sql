-- 014 · Desglose por almacén de conservados_por_edicion (§4.2.2)
-- `conservados_por_edicion` sigue siendo el total: relational + xml. Las pasadas
-- anteriores solo contaban PostgreSQL, así que su total se copia a `relational`.

ALTER TABLE importacion
    ADD COLUMN IF NOT EXISTS conservados_relational integer NOT NULL DEFAULT 0,
    ADD COLUMN IF NOT EXISTS conservados_xml integer NOT NULL DEFAULT 0;

UPDATE importacion
   SET conservados_relational = conservados_por_edicion
 WHERE conservados_relational = 0
   AND conservados_xml = 0
   AND conservados_por_edicion > 0;
