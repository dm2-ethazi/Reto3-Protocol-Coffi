-- 013 · Anuario docente: texto de todas las varitas y usuarios con contraseña
--
-- 1) `personaje.varitas`: texto único con todas las varitas de la ficha, separadas por
--    «; » y en español («Acebo, pluma de fénix, 27,9 cm; Saúco, pelo de testral, 38,1 cm»).
--    Convive con el compuesto `varita`, que sigue guardando la principal.
-- 2) `usuario`: cuentas de la app de escritorio. Contraseña con PBKDF2 y token fijo por
--    usuario; rol `admin` (gestiona usuarios y operaciones de administración) o `basico`
--    (lee y edita personajes y medios). Android y Unity siguen usando `API_TOKENS`.

ALTER TABLE personaje ADD COLUMN IF NOT EXISTS varitas text;

CREATE TABLE IF NOT EXISTS usuario (
    id                  bigserial PRIMARY KEY,
    usuario             varchar(120) NOT NULL,
    usuario_normalizado varchar(120) NOT NULL UNIQUE,
    password_hash       text NOT NULL,
    token               text NOT NULL UNIQUE,
    rol                 varchar(20) NOT NULL DEFAULT 'basico',
    activo              boolean NOT NULL DEFAULT true,
    creado_en           timestamptz NOT NULL DEFAULT now(),
    actualizado_en      timestamptz NOT NULL DEFAULT now(),

    CONSTRAINT usuario_rol_valido CHECK (rol IN ('admin', 'basico')),
    CONSTRAINT usuario_nombre_valido CHECK (btrim(usuario) <> ''),
    CONSTRAINT usuario_password_hash_valido CHECK (btrim(password_hash) <> ''),
    CONSTRAINT usuario_token_valido CHECK (btrim(token) <> '')
);
