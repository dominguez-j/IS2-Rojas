-- Iconos de servidor. Igual que los emojis, el binario no pasa por este servicio: el
-- cliente lo sube con una URL firmada al bucket pendiente, el servicio de imagenes lo
-- valida, lo copia al bucket validado, genera la miniatura y avisa cada resultado.
--
-- Cada carga es un intento con su propio upload_id: el icono vigente no cambia hasta que
-- uno nuevo se aprueba. Estados: PENDING (esperando el archivo o su validacion),
-- APPROVED (validado), REJECTED, EXPIRED (el archivo no llego a tiempo), CANCELLED (se
-- quito el icono mientras estaba pendiente) y DISCARDED (fue reemplazado o quitado, o
-- se aprobo despues de uno mas nuevo). Solo un APPROVED puede estar seleccionado, y hay
-- a lo sumo uno seleccionado por servidor: ese es el icono que se muestra.
--
-- El recorte se guarda como el de la foto de perfil: dimensiones declaradas y un circulo
-- en escala de 10.000.

CREATE TABLE server_icon_uploads (
    upload_id UUID PRIMARY KEY,
    server_id UUID NOT NULL,
    status VARCHAR(10) NOT NULL,
    selected BOOLEAN NOT NULL DEFAULT FALSE,
    content_type VARCHAR(20) NOT NULL,
    size_bytes BIGINT NOT NULL,
    crop_width INTEGER NOT NULL,
    crop_height INTEGER NOT NULL,
    crop_center_x INTEGER NOT NULL,
    crop_center_y INTEGER NOT NULL,
    crop_radius INTEGER NOT NULL,
    image_object VARCHAR(200),
    thumbnail_state VARCHAR(10) NOT NULL,
    thumbnail_object VARCHAR(200),
    rejection_reason VARCHAR(200),
    upload_expires_at TIMESTAMP NOT NULL,
    created_by VARCHAR(22) NOT NULL,
    created_at TIMESTAMP NOT NULL,

    CONSTRAINT fk_server_icon_uploads_server
    FOREIGN KEY (server_id)
    REFERENCES servers(server_id) ON DELETE CASCADE,

    CONSTRAINT chk_server_icon_uploads_status
    CHECK (status IN ('PENDING', 'APPROVED', 'REJECTED', 'EXPIRED', 'CANCELLED', 'DISCARDED')),
    CONSTRAINT chk_server_icon_uploads_selected
    CHECK (NOT selected OR status = 'APPROVED'),
    CONSTRAINT chk_server_icon_uploads_content_type
    CHECK (content_type IN ('image/png', 'image/jpeg', 'image/webp')),
    CONSTRAINT chk_server_icon_uploads_size
    CHECK (size_bytes BETWEEN 1 AND 5000000),
    CONSTRAINT chk_server_icon_uploads_crop
    CHECK (crop_width BETWEEN 1 AND 100000 AND crop_height BETWEEN 1 AND 100000
        AND crop_center_x BETWEEN 0 AND 10000 AND crop_center_y BETWEEN 0 AND 10000
        AND crop_radius BETWEEN 1 AND 10000),
    CONSTRAINT chk_server_icon_uploads_image_object
    CHECK (status <> 'APPROVED' OR image_object IS NOT NULL),
    CONSTRAINT chk_server_icon_uploads_thumbnail_state
    CHECK (thumbnail_state IN ('PENDING', 'AVAILABLE', 'FAILED')),
    CONSTRAINT chk_server_icon_uploads_thumbnail_object
    CHECK ((thumbnail_state = 'AVAILABLE') = (thumbnail_object IS NOT NULL)),
    CONSTRAINT chk_server_icon_uploads_created_by
    CHECK (char_length(created_by) BETWEEN 3 AND 22 AND created_by = lower(btrim(created_by)))
);

-- Respaldo del caso de uso: nunca dos iconos vigentes en el mismo servidor.
CREATE UNIQUE INDEX uq_server_icon_uploads_selected
    ON server_icon_uploads (server_id) WHERE selected;

CREATE INDEX idx_server_icon_uploads_server ON server_icon_uploads (server_id);
CREATE INDEX idx_server_icon_uploads_pending
    ON server_icon_uploads (upload_expires_at) WHERE status = 'PENDING';

-- Bajas de los archivos de cada intento (pendiente, validado y miniatura), que ejecuta el
-- servicio de imagenes. Sin FK: al borrar el servidor sus intentos se eliminan en cascada,
-- pero la baja de sus archivos sigue hasta que el servicio de imagenes la confirme.

CREATE TABLE server_icon_file_deletions (
    deletion_id UUID PRIMARY KEY,
    upload_id UUID NOT NULL UNIQUE,
    server_id UUID NOT NULL,
    reason VARCHAR(40) NOT NULL,
    not_before TIMESTAMP NOT NULL,
    request_no BIGINT NOT NULL CHECK (request_no > 0),
    requested_at TIMESTAMP NOT NULL,
    completed_at TIMESTAMP
);

CREATE INDEX idx_server_icon_file_deletions_unconfirmed
    ON server_icon_file_deletions (requested_at) WHERE completed_at IS NULL;
