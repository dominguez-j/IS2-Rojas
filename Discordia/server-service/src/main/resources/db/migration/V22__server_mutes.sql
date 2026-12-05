-- Silencio temporal de un miembro: impide enviar mensajes hasta `muted_until`.
-- Se crea al silenciar y se elimina al levantar el silencio manualmente; cuando
-- la duracion vence, el registro deja de tener efecto (la autorizacion lo
-- descarta por `muted_until`) aunque la fila siga presente.

INSERT INTO permissions (code)
VALUES ('mute_members');

CREATE TABLE server_mutes (
    server_id UUID NOT NULL,
    username VARCHAR(22) NOT NULL,
    muted_by VARCHAR(22) NOT NULL,
    muted_at TIMESTAMP NOT NULL,
    muted_until TIMESTAMP NOT NULL,

    PRIMARY KEY (server_id, username),

    CONSTRAINT fk_server_mutes_server
    FOREIGN KEY (server_id)
    REFERENCES servers(server_id) ON DELETE CASCADE,

    CONSTRAINT chk_server_mutes_username
    CHECK (char_length(username) BETWEEN 3 AND 22 AND username = lower(btrim(username))),
    CONSTRAINT chk_server_mutes_muted_by
    CHECK (char_length(muted_by) BETWEEN 3 AND 22 AND muted_by = lower(btrim(muted_by))),
    CONSTRAINT chk_server_mutes_window
    CHECK (muted_until > muted_at)
);
