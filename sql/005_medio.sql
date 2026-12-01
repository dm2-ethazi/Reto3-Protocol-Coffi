-- 005 · Metadatos de medios (contrato §5.1, §4.5)
-- Los bytes viven en ANR1; aquí solo van los metadatos y la referencia lógica.

CREATE TABLE IF NOT EXISTS medio (
    id              bigserial PRIMARY KEY,
    slug            text NOT NULL REFERENCES personaje (slug)
                                     ON UPDATE CASCADE ON DELETE CASCADE,
    tipo            text NOT NULL CHECK (tipo IN ('retrato', 'video')),
    mime            text,
    bytes           bigint CHECK (bytes IS NULL OR bytes >= 0),
    sha256          text,
    ancho           int CHECK (ancho IS NULL OR ancho > 0),
    alto            int CHECK (alto IS NULL OR alto > 0),
    duracion_s      smallint CHECK (duracion_s IS NULL OR duracion_s BETWEEN 1 AND 60),
    origen          text CHECK (origen IS NULL OR origen IN ('camara', 'galeria')),
    actualizado_en  timestamptz NOT NULL DEFAULT now(),

    CONSTRAINT medio_slug_tipo_unico UNIQUE (slug, tipo)
);

CREATE INDEX IF NOT EXISTS medio_slug_idx
    ON medio (slug);
