-- Q1 · Personajes de Vitoria-Gasteiz.
-- Proyecta y filtra atributos del compuesto sin JOIN; usa el índice de expresión
-- personaje_ubicacion_lugar_idx sobre (ubicacion).nombre_lugar.
SELECT nombre,
       (ubicacion).nombre_lugar AS lugar,
       round((ubicacion).latitud, 4) AS latitud_redondeada
  FROM personaje
 WHERE (ubicacion).nombre_lugar = 'Vitoria-Gasteiz'
 ORDER BY nombre;
