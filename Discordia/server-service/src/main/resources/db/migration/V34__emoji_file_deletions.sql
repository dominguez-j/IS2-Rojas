-- Bajas de los archivos de emojis en los buckets, que ejecuta el servicio de imagenes.
-- Se pide una por emoji rechazado, vencido o de un servidor borrado; un emoji dado de baja
-- por su servidor conserva la imagen para el historial de mensajes y no tiene fila aca.
--
-- Sin FK a server_emojis: al borrar el servidor sus emojis se eliminan en cascada, pero la
-- baja de sus archivos tiene que seguir hasta que el servicio de imagenes la confirme.
-- request_no crece con cada nuevo pedido de la misma baja; deletion_id no cambia.

CREATE TABLE emoji_file_deletions (
    deletion_id UUID PRIMARY KEY,
    emoji_id UUID NOT NULL UNIQUE,
    server_id UUID NOT NULL,
    reason VARCHAR(40) NOT NULL,
    not_before TIMESTAMP NOT NULL,
    request_no BIGINT NOT NULL CHECK (request_no > 0),
    requested_at TIMESTAMP NOT NULL,
    completed_at TIMESTAMP
);

CREATE INDEX idx_emoji_file_deletions_unconfirmed
    ON emoji_file_deletions (requested_at) WHERE completed_at IS NULL;
