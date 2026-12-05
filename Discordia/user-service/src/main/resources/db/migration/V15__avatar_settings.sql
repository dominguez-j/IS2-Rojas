CREATE TABLE avatar_settings (
    username VARCHAR(22) PRIMARY KEY REFERENCES users(username) ON DELETE CASCADE,
    fallback_color VARCHAR(7) CHECK (fallback_color IS NULL OR fallback_color ~ '^#[0-9A-F]{6}$'),
    removed_through_sequence BIGINT NOT NULL DEFAULT 0 CHECK (removed_through_sequence >= 0)
);
