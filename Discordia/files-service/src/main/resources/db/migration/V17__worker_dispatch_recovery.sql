CREATE TABLE worker_dispatch_recovery (
    kind text PRIMARY KEY,
    next_scan_at timestamptz NOT NULL DEFAULT '-infinity'
);

INSERT INTO worker_dispatch_recovery (kind) VALUES ('PUBLISH_OUTBOX');
