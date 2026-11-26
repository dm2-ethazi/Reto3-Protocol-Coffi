-- 004 · Personaje: 19 columnas, tipos compuestos, array e índices (contrato §4.2, §5.1)
-- El contrato dice «17» en §5.1 y el issue «18»; §4.2.2 exige campos_editados, así que
-- el esquema tiene 19 y la marca queda documentada en sql/README.md.

CREATE TABLE IF NOT EXISTS personaje (
    id                bigserial PRIMARY KEY,
    slug              text NOT NULL UNIQUE,
    nombre            text NOT NULL,
    nombre_original   text,
    casa              varchar(20) REFERENCES casa (nombre)
                                  ON UPDATE CASCADE ON DELETE RESTRICT,
    rol               varchar(30),
    descripcion       text,
    vivo              boolean,
    alias             text[] NOT NULL DEFAULT '{}',
    varita            tipo_varita,
    ubicacion         tipo_ubicacion,
    retrato_ref       text,
    video_ref         text,
    video_duracion_s  smallint,
    import_id         uuid REFERENCES importacion (id)
                              ON UPDATE CASCADE ON DELETE SET NULL,
    actualizado_en    timestamptz NOT NULL DEFAULT now(),
    row_hash          text NOT NULL,
    borrado_en        timestamptz,
    campos_editados   jsonb NOT NULL DEFAULT '[]'::jsonb,

    CONSTRAINT personaje_slug_formato
        CHECK (slug ~ '^[a-z0-9]+(-[a-z0-9]+)*$'),
    CONSTRAINT personaje_alias_sin_vacios
        CHECK (array_position(alias, '') IS NULL),
    CONSTRAINT personaje_video_duracion
        CHECK (video_duracion_s IS NULL OR video_duracion_s BETWEEN 1 AND 60),
    CONSTRAINT personaje_campos_editados_array
        CHECK (jsonb_typeof(campos_editados) = 'array'),
    CONSTRAINT personaje_ubicacion_completa
        CHECK (
            ubicacion IS NULL
            OR (
                (ubicacion).latitud IS NOT NULL
                AND (ubicacion).longitud IS NOT NULL
                AND (ubicacion).latitud BETWEEN -90 AND 90
                AND (ubicacion).longitud BETWEEN -180 AND 180
                AND (ubicacion).nombre_lugar IS NOT NULL
                AND btrim((ubicacion).nombre_lugar) <> ''
            )
        )
);

-- Búsqueda por alias exacto (§5.2 Q2).
CREATE INDEX IF NOT EXISTS personaje_alias_gin
    ON personaje USING gin (alias);

-- Filtro más frecuente de la API.
CREATE INDEX IF NOT EXISTS personaje_casa_idx
    ON personaje (casa);

-- Q1: proyecta y filtra (ubicacion).nombre_lugar sin JOIN.
CREATE INDEX IF NOT EXISTS personaje_ubicacion_lugar_idx
    ON personaje (((ubicacion).nombre_lugar));
