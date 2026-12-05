-- Cola durable para el cleanup asíncrono de un servidor borrado.
-- La fila se inserta en la misma transacción que el soft delete sincrónico del servidor.
CREATE TABLE server_deletion_jobs (
    job_id UUID PRIMARY KEY DEFAULT uuidv7(),
    server_id UUID NOT NULL UNIQUE,
    requested_by VARCHAR(22) NOT NULL,
    requested_at TIMESTAMP NOT NULL,
    status VARCHAR(16) NOT NULL DEFAULT 'PENDING',
    completed_at TIMESTAMP,

    CONSTRAINT chk_server_deletion_jobs_status
        CHECK (status IN ('PENDING', 'COMPLETED')),
    CONSTRAINT chk_server_deletion_jobs_requested_by
        CHECK (char_length(requested_by) BETWEEN 3 AND 22 AND requested_by = lower(btrim(requested_by)))
);

CREATE INDEX idx_server_deletion_jobs_pending
    ON server_deletion_jobs (requested_at)
    WHERE status = 'PENDING';

-- Servidores que ya estaban soft-deleted antes de existir la cola: se encolan una vez.
INSERT INTO server_deletion_jobs (server_id, requested_by, requested_at, status)
SELECT server_id, COALESCE(deleted_by, owner_username), deleted_at, 'PENDING'
FROM servers
WHERE deleted_at IS NOT NULL
ON CONFLICT (server_id) DO NOTHING;
