-- Emojis personalizados de un servidor. El binario no pasa por este servicio: el cliente
-- lo sube con una URL firmada al bucket pendiente, el servicio de imagenes lo valida y
-- lo copia al bucket validado, y avisa el resultado. Aca se guarda el estado y, una vez
-- aprobado, el nombre del objeto validado.
--
-- Estados: PENDING (esperando el archivo o su validacion; ya ocupa un lugar),
-- AVAILABLE (aprobado), REJECTED (el servicio de imagenes lo rechazo) y EXPIRED (el
-- archivo nunca llego a tiempo). REJECTED y EXPIRED no ocupan lugar.
-- El borrado es logico y solo aplica a AVAILABLE: el emoji deja de estar disponible
-- para contenido nuevo, pero la fila se conserva para que el contenido historico que
-- lo referencia por id lo siga resolviendo.

INSERT INTO permissions (code)
VALUES ('manage_emojis');

CREATE TABLE server_emojis (
    emoji_id UUID PRIMARY KEY,
    server_id UUID NOT NULL,
    name VARCHAR(32) NOT NULL,
    status VARCHAR(10) NOT NULL,
    content_type VARCHAR(20) NOT NULL,
    size_bytes BIGINT NOT NULL,
    image_object VARCHAR(200),
    rejection_reason VARCHAR(200),
    upload_expires_at TIMESTAMP NOT NULL,
    created_by VARCHAR(22) NOT NULL,
    created_at TIMESTAMP NOT NULL,
    deleted_by VARCHAR(22),
    deleted_at TIMESTAMP,

    CONSTRAINT fk_server_emojis_server
    FOREIGN KEY (server_id)
    REFERENCES servers(server_id) ON DELETE CASCADE,

    CONSTRAINT chk_server_emojis_status
    CHECK (status IN ('PENDING', 'AVAILABLE', 'REJECTED', 'EXPIRED')),
    CONSTRAINT chk_server_emojis_content_type
    CHECK (content_type IN ('image/png', 'image/webp', 'image/gif')),
    CONSTRAINT chk_server_emojis_size
    CHECK (size_bytes BETWEEN 1 AND 5242880),
    CONSTRAINT chk_server_emojis_image_object
    CHECK ((status = 'AVAILABLE') = (image_object IS NOT NULL)),
    CONSTRAINT chk_server_emojis_created_by
    CHECK (char_length(created_by) BETWEEN 3 AND 22 AND created_by = lower(btrim(created_by))),
    CONSTRAINT chk_server_emojis_deleted_by
    CHECK (deleted_by IS NULL OR (char_length(deleted_by) BETWEEN 3 AND 22 AND deleted_by = lower(btrim(deleted_by))))
);

-- Respaldo de la validacion del caso de uso ante dos cargas concurrentes con el
-- mismo nombre: la segunda choca aca y se responde 409. Cuentan los que ocupan lugar.
CREATE UNIQUE INDEX uq_server_emojis_active_name
    ON server_emojis (server_id, lower(name))
    WHERE deleted_at IS NULL AND status IN ('PENDING', 'AVAILABLE');

CREATE INDEX idx_server_emojis_server ON server_emojis (server_id);
CREATE INDEX idx_server_emojis_pending ON server_emojis (upload_expires_at) WHERE status = 'PENDING';
