CREATE TABLE push_permission_recovery (
    singleton BOOLEAN PRIMARY KEY DEFAULT TRUE CHECK (singleton),
    bucket BIGINT NOT NULL,
    cutoff TIMESTAMPTZ NOT NULL,
    token UUID,
    lease_until TIMESTAMPTZ,
    completed BOOLEAN NOT NULL DEFAULT FALSE
);
