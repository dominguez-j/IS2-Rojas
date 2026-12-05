ALTER TABLE upload_control ALTER COLUMN source_bucket DROP NOT NULL;
ALTER TABLE upload_control ALTER COLUMN source_object DROP NOT NULL;
ALTER TABLE upload_control ALTER COLUMN source_generation DROP NOT NULL;
ALTER TABLE upload_control ADD CONSTRAINT upload_source_complete
 CHECK ((source_bucket IS NOT NULL AND source_object IS NOT NULL AND source_generation IS NOT NULL)
 OR (source_bucket IS NULL AND source_object IS NULL AND source_generation IS NULL AND deletion_requested_at IS NOT NULL));
ALTER TABLE deletion_request ADD COLUMN reason TEXT;
ALTER TABLE deletion_request DROP CONSTRAINT deletion_request_upload_id_key;
ALTER TABLE deletion_request ADD COLUMN fence_generation BIGINT CHECK (fence_generation > 0);
CREATE TABLE deletion_delivery (
 deletion_id UUID NOT NULL REFERENCES deletion_request(deletion_id),
 request_no BIGINT NOT NULL CHECK (request_no > 0),
 event_id UUID NOT NULL UNIQUE,
 payload_hash TEXT NOT NULL,
 PRIMARY KEY (deletion_id, request_no)
);
CREATE INDEX deletion_active ON deletion_request(not_before, deletion_id) WHERE state = 'ACTIVE';
