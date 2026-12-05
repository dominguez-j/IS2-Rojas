-- Campos para auditoria y acciones de resolucion de reportes.
-- Esto permite registrar que accion se tomo (mute, ban, etc.) y por quien.

ALTER TABLE server_reports ADD COLUMN resolved_by VARCHAR(22);
ALTER TABLE server_reports ADD COLUMN resolved_at TIMESTAMP;
ALTER TABLE server_reports ADD COLUMN action_taken VARCHAR(64);
ALTER TABLE server_reports ADD COLUMN action_details JSONB;

-- Constraints para los nuevos campos
ALTER TABLE server_reports
ADD CONSTRAINT chk_server_reports_resolved_by
CHECK (resolved_by IS NULL OR (char_length(resolved_by) BETWEEN 3 AND 22 AND resolved_by = lower(btrim(resolved_by))));

ALTER TABLE server_reports
ADD CONSTRAINT chk_server_reports_action_taken
CHECK (
    action_taken IS NULL
    OR action_taken = 'none'
    OR action_taken ~ '^(message_deleted|user_muted|user_banned|user_kicked)(,(message_deleted|user_muted|user_banned|user_kicked))*$'
);

-- Indice para buscar reportes resueltos por moderador
CREATE INDEX idx_server_reports_resolved ON server_reports (server_id, resolved_at DESC) WHERE resolved_at IS NOT NULL;

ALTER TABLE server_reports ADD COLUMN message_channel_id UUID;

CREATE INDEX idx_server_reports_message_channel
    ON server_reports (message_channel_id)
    WHERE message_channel_id IS NOT NULL;
