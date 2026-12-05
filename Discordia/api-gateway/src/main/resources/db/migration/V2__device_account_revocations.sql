CREATE INDEX ix_device_account_links_removing ON device_account_links (updated_at, sid)
    WHERE state = 'removing';

CREATE TABLE device_revocation_outbox (
    event_id UUID PRIMARY KEY,
    installation_id UUID NOT NULL REFERENCES device_installations (id) ON DELETE RESTRICT,
    session_id UUID NOT NULL UNIQUE,
    occurred_at TIMESTAMPTZ NOT NULL,
    next_attempt_at TIMESTAMPTZ NOT NULL
);

CREATE INDEX ix_device_revocation_outbox_next ON device_revocation_outbox (next_attempt_at, event_id);
CREATE INDEX ix_device_revocation_outbox_installation ON device_revocation_outbox (installation_id);
