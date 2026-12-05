ALTER TABLE server_deletion_jobs
    DROP CONSTRAINT chk_server_deletion_jobs_status;

ALTER TABLE server_deletion_jobs
    ADD CONSTRAINT chk_server_deletion_jobs_status
        CHECK (status IN ('PENDING', 'PROCESSING', 'COMPLETED'));

ALTER TABLE server_deletion_jobs
    ADD COLUMN owner_token UUID,
    ADD COLUMN lease_expires_at TIMESTAMP,
    ADD COLUMN attempts INTEGER NOT NULL DEFAULT 0;

DROP INDEX idx_server_deletion_jobs_pending;
CREATE INDEX idx_server_deletion_jobs_claim
    ON server_deletion_jobs (requested_at)
    WHERE status IN ('PENDING', 'PROCESSING');
