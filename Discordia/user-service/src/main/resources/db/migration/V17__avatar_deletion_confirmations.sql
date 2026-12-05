CREATE TABLE avatar_deletions (
    deletion_id UUID PRIMARY KEY,
    version BIGINT NOT NULL DEFAULT 0,
    upload_id UUID NOT NULL,
    objects TEXT NOT NULL,
    reason VARCHAR(200) NOT NULL,
    not_before TIMESTAMPTZ NOT NULL,
    request_number BIGINT NOT NULL CHECK (request_number > 0),
    event_id UUID NOT NULL,
    retry_after TIMESTAMPTZ NOT NULL,
    completed_at TIMESTAMPTZ
);
CREATE INDEX avatar_deletion_pending ON avatar_deletions(retry_after) WHERE completed_at IS NULL;
CREATE TABLE avatar_deletion_inbox (
    event_id UUID PRIMARY KEY,
    deletion_id UUID NOT NULL REFERENCES avatar_deletions(deletion_id),
    processed_at TIMESTAMPTZ NOT NULL
);

-- Recover historical obligations without altering messages already published.
-- Object keys produced by User are ASCII UUID paths; the identity matches Java nameUUIDFromBytes.
WITH legacy AS (
    SELECT event_id, created_at, published_at, payload::jsonb AS body
    FROM outbox_events
    WHERE event_type = 'AvatarObjectsDeletionRequested.v1'
      AND NOT (payload::jsonb ? 'deletion_id')
), scopes AS (
    SELECT l.event_id, l.created_at, l.published_at, l.body,
           md5('avatar-delete:' || (l.body->>'upload_id') ||
               string_agg(':' || length(o.value->>'bucket') || ':' || (o.value->>'bucket')
                   || ':' || length(o.value->>'object') || ':' || (o.value->>'object')
                   || ':' || (o.value->>'generation'), ''
                   ORDER BY (o.value->>'bucket') COLLATE "C", (o.value->>'object') COLLATE "C",
                            (o.value->>'generation')::bigint)) AS identity_hash,
           jsonb_agg(jsonb_build_object('bucket', o.value->>'bucket',
                     'name', o.value->>'object', 'generation', (o.value->>'generation')::bigint)
                     ORDER BY o.ordinality)::text AS objects
    FROM legacy l
    CROSS JOIN LATERAL jsonb_array_elements(l.body->'objects') WITH ORDINALITY AS o(value, ordinality)
    GROUP BY l.event_id, l.created_at, l.published_at, l.body
), identified AS (
    SELECT *,
           (substr(identity_hash, 1, 12) || '3' || substr(identity_hash, 14, 3)
            || substr('89ab', ((('x' || substr(identity_hash, 17, 1))::bit(4)::int & 3) + 1), 1)
            || substr(identity_hash, 18))::uuid AS deletion_id
    FROM scopes
)
INSERT INTO avatar_deletions(deletion_id, version, upload_id, objects, reason, not_before,
                             request_number, event_id, retry_after)
SELECT DISTINCT ON (deletion_id) deletion_id, 0, (body->>'upload_id')::uuid, objects,
       body->>'reason', (body->>'not_before')::timestamptz, 1, event_id,
       GREATEST((body->>'not_before')::timestamptz, COALESCE(published_at, CURRENT_TIMESTAMP))
           + INTERVAL '24 hours'
FROM identified
ORDER BY deletion_id, created_at DESC, event_id DESC;
