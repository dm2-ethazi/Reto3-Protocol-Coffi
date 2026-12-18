-- Los tokens anteriores dejan de ser válidos sin actualizar filas protegidas por 015.
CREATE TABLE IF NOT EXISTS sesion (
    token_hash text PRIMARY KEY CHECK (token_hash ~ '^[0-9a-f]{64}$'),
    usuario_id bigint NOT NULL REFERENCES usuario(id) ON DELETE CASCADE,
    creado_en timestamptz NOT NULL DEFAULT statement_timestamp(),
    caduca_en timestamptz NOT NULL
);
CREATE INDEX IF NOT EXISTS sesion_usuario ON sesion(usuario_id);
CREATE INDEX IF NOT EXISTS sesion_caducidad ON sesion(caduca_en);
ALTER TABLE usuario DROP COLUMN IF EXISTS token;

-- También revoca las sesiones al reparar la cuenta protegida o cambiar una clave por CLI.
CREATE OR REPLACE FUNCTION f_revocar_sesiones() RETURNS trigger
LANGUAGE plpgsql AS $$
BEGIN
    DELETE FROM sesion WHERE usuario_id = OLD.id;
    RETURN NEW;
END;
$$;

CREATE OR REPLACE TRIGGER usuario_revocar_sesiones
    AFTER UPDATE OF password_hash, rol, activo ON usuario
    FOR EACH ROW EXECUTE FUNCTION f_revocar_sesiones();

DELETE FROM sesion WHERE caduca_en <= now();
