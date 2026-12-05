-- Bloqueo de ingreso de usuarios en un servidor.
-- Se crea al banear, en la misma transaccion que baja la membresia, y se elimina al desbanear:
-- su existencia es lo que impide volver a unirse por invitacion.
-- No guarda motivo ni historial de sanciones: esa responsabilidad es de Moderation, Server solo
-- aplica el efecto sobre la membresia.
CREATE TABLE server_bans (
    server_id UUID NOT NULL,
    username VARCHAR(22) NOT NULL,
    banned_by VARCHAR(22) NOT NULL,
    banned_at TIMESTAMP NOT NULL,

    PRIMARY KEY (server_id, username),

    CONSTRAINT fk_server_bans_server
    FOREIGN KEY (server_id)
    REFERENCES servers(server_id),

    CONSTRAINT chk_server_bans_username
    CHECK (char_length(username) BETWEEN 3 AND 22 AND username = lower(btrim(username))),
    CONSTRAINT chk_server_bans_banned_by
    CHECK (char_length(banned_by) BETWEEN 3 AND 22 AND banned_by = lower(btrim(banned_by)))
);

CREATE INDEX idx_server_bans_username
    ON server_bans (username);
