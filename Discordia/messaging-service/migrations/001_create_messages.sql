-- Mensajes e historial del servicio de Mensajería.
--
-- `seq` es un BIGSERIAL global y funciona como cursor de historial y reconexión:
-- el orden cronológico coincide con el orden de inserción, sin coordinación entre instancias.
--
-- `scope_type` y `scope_id` permiten reutilizar la tabla para DMs sin migración disruptiva:
-- para canales, `scope_id` es el UUID del canal de Server Service (sin foreign key, ADR-002).
--
-- El borrado es lógico: `deleted_at` conserva el registro para moderación y permite
-- propagar tombstones en el catch-up; el historial los filtra.
CREATE TABLE IF NOT EXISTS messages (
    id UUID PRIMARY KEY,
    seq BIGSERIAL UNIQUE NOT NULL,
    scope_type VARCHAR(16) NOT NULL,
    scope_id UUID NOT NULL,
    author_username VARCHAR(22) NOT NULL,
    content TEXT NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    edited_at TIMESTAMPTZ,
    deleted_at TIMESTAMPTZ,
    deleted_by VARCHAR(22),
    nonce UUID NOT NULL,
    CONSTRAINT chk_messages_scope_type CHECK (scope_type IN ('channel', 'dm')),
    CONSTRAINT chk_messages_content_len CHECK (char_length(content) BETWEEN 1 AND 2000)
);

CREATE INDEX IF NOT EXISTS idx_messages_scope_seq
    ON messages (scope_type, scope_id, seq);

CREATE UNIQUE INDEX IF NOT EXISTS uq_messages_author_nonce
    ON messages (author_username, nonce);
