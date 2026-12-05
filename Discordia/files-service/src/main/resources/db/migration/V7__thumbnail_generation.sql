ALTER TABLE worker_task DROP CONSTRAINT worker_task_kind_check;
ALTER TABLE worker_task ADD CONSTRAINT worker_task_kind_check
 CHECK (kind IN ('DELETE', 'RECONCILE', 'PUBLISH_OUTBOX', 'VALIDATE_IMAGE', 'GENERATE_THUMBNAIL'));

CREATE TABLE thumbnail_generation (
 upload_id UUID PRIMARY KEY REFERENCES upload_control(upload_id),
 payload JSONB NOT NULL CHECK (jsonb_typeof(payload) = 'object')
);

-- Las obligaciones existentes también deben conocer la clave antes de que exista una TN.
UPDATE deletion_request d SET locations = d.locations || COALESCE((
 SELECT jsonb_agg(jsonb_build_object('bucket', location->>'bucket',
   'object', 'thumbnails/' || d.upload_id::text || '.webp'))
 FROM jsonb_array_elements(d.locations) location
 WHERE location->>'object' = 'avatars/' || d.upload_id::text
), '[]'::jsonb);
