-- 003 · Importación de PotterDB (contrato §4.2, §5.1)
-- Va antes que personaje porque personaje.import_id la referencia.

CREATE TABLE IF NOT EXISTS importacion (
    id                       uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    iniciada_en              timestamptz NOT NULL DEFAULT now(),
    terminada_en             timestamptz,
    paginas                  int NOT NULL DEFAULT 0 CHECK (paginas >= 0),
    altas                    int NOT NULL DEFAULT 0 CHECK (altas >= 0),
    actualizaciones          int NOT NULL DEFAULT 0 CHECK (actualizaciones >= 0),
    conservados_por_edicion  int NOT NULL DEFAULT 0 CHECK (conservados_por_edicion >= 0),
    descartes                int NOT NULL DEFAULT 0 CHECK (descartes >= 0),
    lapsus                   int NOT NULL DEFAULT 0 CHECK (lapsus >= 0),
    duracion_ms              int CHECK (duracion_ms >= 0),
    estado                   text NOT NULL DEFAULT 'en_curso'
);

CREATE INDEX IF NOT EXISTS importacion_iniciada_en_idx
    ON importacion (iniciada_en DESC);
