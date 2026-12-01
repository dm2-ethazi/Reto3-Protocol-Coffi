-- Q5 · Cambia solo nombre_lugar recomponiendo el compuesto con latitud y longitud almacenadas.
-- Uso: psql "$DATABASE_URL" -v slug=hermione-granger -v lugar='Bilbao' \
--                            -f queries/05_renombrar_lugar.sql
UPDATE personaje AS p
   SET ubicacion = ROW((p.ubicacion).latitud,
                       (p.ubicacion).longitud,
                       :'lugar'::varchar)::tipo_ubicacion,
       actualizado_en = now()
 WHERE p.slug = :'slug'
   AND p.ubicacion IS NOT NULL
 RETURNING p.slug,
           (p.ubicacion).latitud AS latitud,
           (p.ubicacion).longitud AS longitud,
           (p.ubicacion).nombre_lugar AS lugar;
