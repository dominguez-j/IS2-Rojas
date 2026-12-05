-- Hasta qué mensaje leyó cada usuario en cada conversación directa.
--
-- Misma semántica que `channel_read_states`: `last_read_seq` es un `seq` de `messages` y el
-- contenido sin leer es el de otro autor con `seq` mayor. `conversation_id` es interno de
-- Messaging, por eso puede tener foreign key.
CREATE TABLE IF NOT EXISTS conversation_read_states (
    username VARCHAR(22) NOT NULL,
    conversation_id UUID NOT NULL REFERENCES dm_conversations (id) ON DELETE CASCADE,
    last_read_seq BIGINT NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    PRIMARY KEY (username, conversation_id),
    CONSTRAINT chk_conversation_read_states_seq CHECK (last_read_seq >= 0)
);
