WITH candidates AS (
    SELECT DISTINCT ON (o.event_id) o.event_id, t.task_id
    FROM outbox o
    JOIN worker_task t ON t.payload->>'event_id' = o.event_id::text
    WHERE o.state = 'EXHAUSTED'
      AND t.kind = 'PUBLISH_OUTBOX'
      AND t.state = 'EXHAUSTED'
    ORDER BY o.event_id, t.created_at DESC, t.task_id DESC
), reactivated AS (
    UPDATE worker_task t
    SET state = 'READY'
    FROM candidates c
    WHERE t.task_id = c.task_id
    RETURNING c.event_id
)
UPDATE outbox o
SET state = 'PENDING'
FROM reactivated r
WHERE o.event_id = r.event_id;
