CREATE TABLE IF NOT EXISTS push_binding_reconciliations (
    environment VARCHAR(64) PRIMARY KEY,
    last_bucket BIGINT NOT NULL
);
