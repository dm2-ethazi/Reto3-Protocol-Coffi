-- 015 · Administrador protegido
--
-- Una cuenta de `usuario` marcada `protegido` no se puede editar, desactivar, borrar ni
-- vaciar desde la API, la CLI ni un cliente SQL cualquiera: siempre queda un acceso.
-- Solo el arranque de la API la crea y la repara, y para ello activa en SU transacción
-- el ajuste local `anuario.admin_protegido = 'on'` (`set_config(..., true)`), que
-- desaparece al terminar la transacción.
--
-- 1) `usuario.protegido`: a lo sumo una fila (índice único parcial).
-- 2) Trigger por fila: rechaza UPDATE y DELETE de una fila protegida, insertar una
--    protegida y marcar o desmarcar una existente.
-- 3) Trigger de TRUNCATE: lo rechaza si existe una fila protegida.

ALTER TABLE usuario ADD COLUMN IF NOT EXISTS protegido boolean NOT NULL DEFAULT false;

CREATE UNIQUE INDEX IF NOT EXISTS usuario_protegido_unico
    ON usuario (protegido)
    WHERE protegido;

CREATE OR REPLACE FUNCTION f_usuario_protegido() RETURNS trigger
LANGUAGE plpgsql AS $$
BEGIN
    IF coalesce(current_setting('anuario.admin_protegido', true), '') = 'on' THEN
        IF TG_OP = 'DELETE' THEN
            RETURN OLD;
        END IF;
        RETURN NEW;
    END IF;

    IF TG_OP = 'TRUNCATE' THEN
        IF EXISTS (SELECT 1 FROM usuario WHERE protegido) THEN
            RAISE EXCEPTION 'la cuenta de administrador protegida no se puede vaciar'
                USING ERRCODE = '42501';
        END IF;
        RETURN NULL;
    END IF;

    IF (TG_OP IN ('UPDATE', 'DELETE') AND OLD.protegido)
       OR (TG_OP IN ('INSERT', 'UPDATE') AND NEW.protegido) THEN
        RAISE EXCEPTION 'la cuenta de administrador protegida no se puede %', lower(TG_OP)
            USING ERRCODE = '42501';
    END IF;

    IF TG_OP = 'DELETE' THEN
        RETURN OLD;
    END IF;
    RETURN NEW;
END;
$$;

DROP TRIGGER IF EXISTS usuario_protegido_fila ON usuario;
CREATE TRIGGER usuario_protegido_fila
    BEFORE INSERT OR UPDATE OR DELETE ON usuario
    FOR EACH ROW EXECUTE FUNCTION f_usuario_protegido();

DROP TRIGGER IF EXISTS usuario_protegido_truncate ON usuario;
CREATE TRIGGER usuario_protegido_truncate
    BEFORE TRUNCATE ON usuario
    FOR EACH STATEMENT EXECUTE FUNCTION f_usuario_protegido();
