CREATE OR REPLACE VIEW broker_work_dispatch AS
SELECT 'AVATAR_DELETE' AS flow, task_id, created_at, dispatch_confirmed_at, state, eligible_at
FROM avatar_deletion_dispatch
UNION ALL
SELECT kind, task_id, created_at, dispatch_confirmed_at, state,
       CASE WHEN state = 'RUNNING' THEN lease_until ELSE next_attempt_at END
FROM worker_task WHERE kind IN ('VALIDATE_IMAGE', 'GENERATE_THUMBNAIL');

INSERT INTO worker_dispatch_recovery (kind) VALUES ('GENERATE_THUMBNAIL');
