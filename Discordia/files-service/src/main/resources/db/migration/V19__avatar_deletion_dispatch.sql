ALTER TABLE worker_task ADD COLUMN dispatch_confirmed_at timestamptz;

CREATE VIEW avatar_deletion_dispatch AS
SELECT t.task_id, t.created_at, t.dispatch_confirmed_at, t.state,
       CASE WHEN t.state = 'RUNNING' THEN t.lease_until ELSE t.next_attempt_at END AS eligible_at
FROM worker_task t
JOIN deletion_request d ON d.deletion_id = CAST(t.payload->>'deletion_id' AS uuid)
WHERE t.kind = 'DELETE' AND d.upload_kind = 'AVATAR';

INSERT INTO worker_dispatch_recovery (kind) VALUES ('AVATAR_DELETE');
