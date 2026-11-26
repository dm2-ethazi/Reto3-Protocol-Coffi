-- 002 · Casas de Hogwarts (contrato §5.1, §4.2)
-- «Sin casa» es casa NULL: no existe una fila comodín.

CREATE TABLE IF NOT EXISTS casa (
    nombre varchar(20) PRIMARY KEY
);

INSERT INTO casa (nombre)
VALUES ('Gryffindor'), ('Slytherin'), ('Ravenclaw'), ('Hufflepuff')
ON CONFLICT (nombre) DO NOTHING;
