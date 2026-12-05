-- Cursor de cambios para el catch-up de reconexión.
--
-- `seq` conserva el orden histórico y no cambia al editar o borrar. `change_seq`
-- se asigna en cada alta, edición y borrado lógico, usando la misma secuencia
-- global de mensajes. El delta puede pedir `change_seq > afterChangeSeq` sin
-- alterar el orden ni el `seq` original de cada mensaje.
ALTER TABLE messages
    ADD COLUMN IF NOT EXISTS change_seq BIGINT;

UPDATE messages
SET change_seq = seq
WHERE change_seq IS NULL;

ALTER TABLE messages
    ALTER COLUMN change_seq SET NOT NULL,
    ALTER COLUMN change_seq SET DEFAULT nextval('messages_seq_seq');

CREATE INDEX IF NOT EXISTS idx_messages_scope_change_seq
    ON messages (scope_type, scope_id, change_seq);
