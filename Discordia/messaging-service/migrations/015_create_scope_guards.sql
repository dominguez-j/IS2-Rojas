-- Guarda transaccional por ámbito para coordinar la purga con las escrituras.
--
-- El mensaje de canal se inserta en la misma transacción que lee esta fila con
-- FOR SHARE. La purga marca `deleted_at` con un UPSERT y borra los mensajes en
-- una sola transacción. Así, si la purga gana la carrera, el envío en vuelo ve
-- la guarda y no inserta; si el envío gana, la purga posterior lo borra.
--
-- La fila existe desde el primer envío o desde el evento de baja, por eso el
-- envío hace INSERT ... ON CONFLICT DO NOTHING antes de bloquearla.
CREATE TABLE IF NOT EXISTS scope_guards (
    scope_type VARCHAR(16) NOT NULL,
    scope_id UUID NOT NULL,
    deleted_at TIMESTAMPTZ,
    PRIMARY KEY (scope_type, scope_id),
    CONSTRAINT chk_scope_guards_type CHECK (scope_type IN ('channel', 'dm'))
);
