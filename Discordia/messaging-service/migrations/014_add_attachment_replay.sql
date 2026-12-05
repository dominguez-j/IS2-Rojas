ALTER TABLE prepared_message_attachments
    ADD COLUMN IF NOT EXISTS replay_after TIMESTAMPTZ NOT NULL
        DEFAULT statement_timestamp(),
    ADD COLUMN IF NOT EXISTS replay_token UUID,
    ADD COLUMN IF NOT EXISTS replay_closed BOOLEAN NOT NULL DEFAULT FALSE;

CREATE INDEX IF NOT EXISTS prepared_attachment_replay_pending_idx
    ON prepared_message_attachments (replay_after, upload_id)
    WHERE consumed IS TRUE AND cleanup_closed IS FALSE AND replay_closed IS FALSE
        AND confirmed_generation IS NULL;

CREATE INDEX IF NOT EXISTS attachment_deletion_replay_pending_idx
    ON attachment_deletion_outbox (next_attempt_at, deletion_id)
    WHERE result IS NULL AND confirmed_at IS NOT NULL;

CREATE TABLE IF NOT EXISTS attachment_replay_window (
    id BOOLEAN PRIMARY KEY CHECK (id),
    next_run_at TIMESTAMPTZ NOT NULL
);

INSERT INTO attachment_replay_window (id, next_run_at)
VALUES (TRUE, statement_timestamp() + interval '12 hours') ON CONFLICT (id) DO NOTHING;
