-- Q4 · Sustituye la ubicación completa del personaje y devuelve el lugar escrito.
-- Uso: psql "$DATABASE_URL" -v slug=harry-potter -v lat=40.416775 \
--                            -v lon=-3.703790 -v lugar='Madrid' -f queries/04_sustituir_ubicacion.sql
UPDATE personaje AS p
   SET ubicacion = ROW(:lat::numeric, :lon::numeric, :'lugar'::varchar)::tipo_ubicacion,
       actualizado_en = now()
 WHERE p.slug = :'slug'
 RETURNING p.slug, (p.ubicacion).nombre_lugar AS lugar_nuevo;
