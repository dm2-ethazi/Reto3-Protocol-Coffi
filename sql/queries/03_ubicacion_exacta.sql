-- Q3 · Igualdad del compuesto como una sola unidad: ROW(...)::tipo_ubicacion.
SELECT slug,
       nombre,
       (ubicacion).nombre_lugar AS lugar
  FROM personaje
 WHERE ubicacion = ROW(42.846718, -2.671635, 'Vitoria-Gasteiz')::tipo_ubicacion
 ORDER BY slug;
