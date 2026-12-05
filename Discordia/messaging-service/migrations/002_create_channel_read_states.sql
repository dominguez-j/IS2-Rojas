-- Hasta qué mensaje leyó cada usuario en cada canal, para los indicadores de no leídos.
--
-- `last_read_seq` es un `seq` de `messages`: el canal tiene contenido sin leer si existe un
-- mensaje de otro autor con `seq` mayor. Sin fila, el usuario no leyó nada del canal.
-- `channel_id` es el UUID del canal de Server Service (sin foreign key, ADR-002).
CREATE TABLE IF NOT EXISTS channel_read_states (
    username VARCHAR(22) NOT NULL,
    channel_id UUID NOT NULL,
    last_read_seq BIGINT NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    PRIMARY KEY (username, channel_id),
    CONSTRAINT chk_channel_read_states_seq CHECK (last_read_seq >= 0)
);
