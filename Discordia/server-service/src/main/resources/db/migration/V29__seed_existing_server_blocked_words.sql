CREATE TABLE server_blocked_words_seed (
    server_id UUID PRIMARY KEY,

    CONSTRAINT fk_server_blocked_words_seed_server
    FOREIGN KEY (server_id)
    REFERENCES servers(server_id) ON DELETE CASCADE
);
