-- Registro de auditoria de moderacion: una entrada por sancion ejecutada en el
-- servidor (ban, unban, kick, mute, unmute), con quien la ejecuto, sobre quien y
-- cuando. Server conserva el efecto de la sancion y este registro da trazabilidad;
-- el permiso view_audit_log habilita consultarlo.

INSERT INTO permissions (code)
VALUES ('view_audit_log');

CREATE TABLE moderation_audit_log (
    entry_id BIGSERIAL PRIMARY KEY,
    server_id UUID NOT NULL,
    actor VARCHAR(22) NOT NULL,
    action VARCHAR(16) NOT NULL,
    target_username VARCHAR(22) NOT NULL,
    created_at TIMESTAMP NOT NULL,

    CONSTRAINT fk_moderation_audit_log_server
    FOREIGN KEY (server_id)
    REFERENCES servers(server_id) ON DELETE CASCADE,

    CONSTRAINT chk_moderation_audit_log_actor
    CHECK (char_length(actor) BETWEEN 3 AND 22 AND actor = lower(btrim(actor))),
    CONSTRAINT chk_moderation_audit_log_target
    CHECK (char_length(target_username) BETWEEN 3 AND 22 AND target_username = lower(btrim(target_username)))
);

-- La consulta pide las entradas de un servidor de mas reciente a mas viejo.
CREATE INDEX idx_moderation_audit_log_server_time
ON moderation_audit_log (server_id, created_at DESC, entry_id DESC);
