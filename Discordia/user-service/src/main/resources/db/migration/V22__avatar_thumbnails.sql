-- Miniatura terminal por carga. No reemplaza la aprobación del original.
CREATE TABLE avatar_thumbnails (
    upload_id UUID PRIMARY KEY REFERENCES avatar_uploads(upload_id) ON DELETE CASCADE,
    status VARCHAR(16) NOT NULL CHECK (status IN ('AVAILABLE', 'FAILED', 'INVALIDATED')),
    thumbnail_bucket VARCHAR(222),
    thumbnail_object VARCHAR(1024),
    thumbnail_generation BIGINT,
    content_type VARCHAR(32),
    size_bytes BIGINT,
    width INTEGER,
    height INTEGER,
    failure_reason VARCHAR(64),
    completed_at TIMESTAMPTZ NOT NULL,
    invalidated_at TIMESTAMPTZ,
    CHECK (
        (status = 'AVAILABLE'
            AND thumbnail_bucket IS NOT NULL
            AND thumbnail_object IS NOT NULL
            AND thumbnail_generation IS NOT NULL AND thumbnail_generation > 0
            AND content_type = 'image/webp'
            AND size_bytes BETWEEN 1 AND 300000
            AND width BETWEEN 1 AND 256
            AND height BETWEEN 1 AND 256
            AND failure_reason IS NULL
            AND invalidated_at IS NULL)
        OR
        (status = 'FAILED'
            AND thumbnail_bucket IS NULL
            AND thumbnail_object IS NULL
            AND thumbnail_generation IS NULL
            AND content_type IS NULL
            AND size_bytes IS NULL
            AND width IS NULL
            AND height IS NULL
            AND failure_reason IN ('OUTPUT_TOO_LARGE', 'INVALID_OUTPUT',
                'INVALID_OUTPUT_DIMENSIONS', 'TECHNICAL_ATTEMPTS_EXHAUSTED')
            AND invalidated_at IS NULL)
        OR
        (status = 'INVALIDATED'
            AND invalidated_at IS NOT NULL
            AND (
                (thumbnail_bucket IS NOT NULL
                    AND thumbnail_object IS NOT NULL
                    AND thumbnail_generation IS NOT NULL AND thumbnail_generation > 0
                    AND content_type = 'image/webp'
                    AND size_bytes BETWEEN 1 AND 300000
                    AND width BETWEEN 1 AND 256
                    AND height BETWEEN 1 AND 256
                    AND failure_reason IS NULL)
                OR
                (thumbnail_bucket IS NULL
                    AND thumbnail_object IS NULL
                    AND thumbnail_generation IS NULL
                    AND content_type IS NULL
                    AND size_bytes IS NULL
                    AND width IS NULL
                    AND height IS NULL
                    AND failure_reason IN ('OUTPUT_TOO_LARGE', 'INVALID_OUTPUT',
                        'INVALID_OUTPUT_DIMENSIONS', 'TECHNICAL_ATTEMPTS_EXHAUSTED'))))
    )
);

CREATE TABLE avatar_thumbnail_inbox (
    event_id UUID PRIMARY KEY,
    upload_id UUID NOT NULL REFERENCES avatar_uploads(upload_id) ON DELETE CASCADE,
    processed_at TIMESTAMPTZ NOT NULL
);
