-- 012 · Topes de las listas de la ficha: alias 3, familia 5, puestos 3 (§4.2, §4.4)
--
-- El importador, los modelos y la capa XML ya cortan las listas al entrar. Esta
-- migración recorta lo que estaba guardado con más elementos de los permitidos.
-- `familia` y `puestos` viven en BaseX: esos documentos se ajustan con la XQuery
-- de mantenimiento del README de sql/.
--
-- Idempotente: solo toca las filas que tienen más alias de los permitidos.

UPDATE personaje
   SET alias = alias[1:3]
 WHERE coalesce(array_length(alias, 1), 0) > 3;

COMMENT ON COLUMN personaje.alias IS
    'Alias del personaje: como mucho tres (contrato §4.2)';
