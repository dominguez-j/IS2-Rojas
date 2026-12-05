-- Palabras prohibidas del servidor: los mensajes que las contienen como palabra
-- completa se bloquean en Messaging. La lista se reemplaza completa (PUT) y la
-- autorizacion interna por canal la adjunta para que Messaging la aplique sin una
-- ida y vuelta extra.

CREATE TABLE server_blocked_words (
    server_id UUID NOT NULL,
    word VARCHAR(64) NOT NULL,

    PRIMARY KEY (server_id, word),

    CONSTRAINT fk_server_blocked_words_server
    FOREIGN KEY (server_id)
    REFERENCES servers(server_id) ON DELETE CASCADE,

    CONSTRAINT chk_server_blocked_words_word
    CHECK (char_length(word) BETWEEN 1 AND 64 AND word = lower(btrim(word)))
);
