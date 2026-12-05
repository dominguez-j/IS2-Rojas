-- Conversaciones directas entre dos usuarios.
--
-- `id` es determinístico (UUIDv5 sobre el par ordenado de usernames), así que dos primeras
-- escrituras concurrentes calculan el mismo id y el índice único del par resuelve la carrera.
-- El par canónico (`user_low < user_high`) evita duplicar A-B y B-A.
CREATE TABLE IF NOT EXISTS dm_conversations (
    id UUID PRIMARY KEY,
    user_low VARCHAR(22) NOT NULL,
    user_high VARCHAR(22) NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT chk_dm_conversations_order CHECK (user_low < user_high)
);

CREATE UNIQUE INDEX IF NOT EXISTS uq_dm_conversations_pair
    ON dm_conversations (user_low, user_high);

CREATE INDEX IF NOT EXISTS idx_dm_conversations_high
    ON dm_conversations (user_high);
