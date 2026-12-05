-- Menciones reconocidas de cada mensaje, para renderizar el contenido con resaltado.
-- Se guardan por token (`user`, `role`, `everyone`) y no como texto libre: el cliente solo
-- resalta lo que el backend resolvió como mención válida.
CREATE TABLE IF NOT EXISTS message_mentions (
    message_id UUID NOT NULL REFERENCES messages (id) ON DELETE CASCADE,
    kind VARCHAR(16) NOT NULL,
    target VARCHAR(30) NOT NULL,
    PRIMARY KEY (message_id, kind, target),
    CONSTRAINT chk_message_mentions_kind CHECK (kind IN ('user', 'role', 'everyone'))
);

-- Destinatarios resueltos de cada mención. `seq` se denormaliza para calcular el indicador de
-- mención no leída sin un join contra `messages`.
CREATE TABLE IF NOT EXISTS message_mention_recipients (
    message_id UUID NOT NULL REFERENCES messages (id) ON DELETE CASCADE,
    seq BIGINT NOT NULL,
    username VARCHAR(22) NOT NULL,
    PRIMARY KEY (message_id, username)
);

CREATE INDEX IF NOT EXISTS idx_message_mention_recipients_user_seq
    ON message_mention_recipients (username, seq);

CREATE INDEX IF NOT EXISTS idx_message_mentions_message
    ON message_mentions (message_id);
