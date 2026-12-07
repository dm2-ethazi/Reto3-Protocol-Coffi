-- 007 · Cerrojo de importación entre procesos y código de error del informe
-- El cerrojo deja de ser un threading.Lock de un solo proceso: la propia tabla garantiza
-- que solo hay una importación `en_curso`, así que dos workers o contenedores no pueden
-- importar a la vez y el segundo recibe 409 IMPORT_IN_PROGRESS.
-- El código del fallo viaja en `error` para que GET /imports/{id} lo exponga sin filtrar
-- mensajes del driver ni secretos.

ALTER TABLE importacion
    ADD COLUMN IF NOT EXISTS error text;

-- Una importación a medias de un arranque anterior no debe impedir el índice nuevo.
UPDATE importacion
   SET estado = 'error',
       error = 'INTERRUPTED',
       terminada_en = now()
 WHERE estado = 'en_curso';

CREATE UNIQUE INDEX IF NOT EXISTS importacion_en_curso_unico
    ON importacion (estado)
    WHERE estado = 'en_curso';
