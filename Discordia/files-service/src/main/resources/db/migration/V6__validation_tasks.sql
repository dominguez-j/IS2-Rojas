-- La entrada de validación se conserva en el payload de una tarea recuperable.
ALTER TABLE worker_task DROP CONSTRAINT worker_task_kind_check;
ALTER TABLE worker_task ADD CONSTRAINT worker_task_kind_check
 CHECK (kind IN ('DELETE', 'RECONCILE', 'PUBLISH_OUTBOX', 'VALIDATE_IMAGE'));
