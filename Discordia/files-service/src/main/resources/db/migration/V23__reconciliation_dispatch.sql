CREATE OR REPLACE VIEW broker_work_dispatch AS
SELECT CASE d.upload_kind WHEN 'AVATAR' THEN 'AVATAR_DELETE' ELSE 'EMOJI_DELETE' END AS flow,
       t.task_id, t.created_at, t.dispatch_confirmed_at, t.state,
       CASE WHEN t.state = 'RUNNING' THEN t.lease_until ELSE t.next_attempt_at END AS eligible_at
FROM worker_task t
JOIN deletion_request d ON d.deletion_id = CAST(t.payload->>'deletion_id' AS uuid)
WHERE t.kind = 'DELETE'
UNION ALL
SELECT kind, task_id, created_at, dispatch_confirmed_at, state,
       CASE WHEN state = 'RUNNING' THEN lease_until ELSE next_attempt_at END
FROM worker_task WHERE kind IN ('VALIDATE_IMAGE', 'GENERATE_THUMBNAIL', 'RECONCILE');

INSERT INTO worker_dispatch_recovery (kind) VALUES ('RECONCILE'), ('MISSING_RECONCILIATION');
