#!/usr/bin/env bash
set -euo pipefail

# Run from the repository root. No production URL, host port or volume is used.
migration_container="discordia-server-username-test-${RANDOM}-${RANDOM}"
migration_image="${POSTGRES_TEST_IMAGE:-postgres:18}"
docker run --detach --name "$migration_container" --env POSTGRES_HOST_AUTH_METHOD=trust "$migration_image" >/dev/null
cleanup() {
    case "$migration_container" in
        discordia-server-username-test-*) docker rm --force "$migration_container" >/dev/null ;;
        *) echo 'Refusing to remove an unexpected container' >&2 ;;
    esac
}
trap cleanup EXIT

for attempt in {1..30}; do
    if docker exec "$migration_container" pg_isready --host 127.0.0.1 --username postgres >/dev/null 2>&1; then break; fi
    sleep 1
done
docker exec "$migration_container" pg_isready --host 127.0.0.1 --username postgres >/dev/null

run_sql() {
    docker exec --interactive "$migration_container" psql --no-psqlrc --username postgres --dbname postgres --set ON_ERROR_STOP=1 --single-transaction
}

run_sql < src/main/resources/db/migration/V1__initial_squema.sql
run_sql < src/main/resources/db/migration/V2__create_server_invitations.sql
run_sql < src/main/resources/db/migration/V3__reference_users_by_username.sql
run_sql < src/main/resources/db/migration/V4__complete_username_references.sql

run_sql <<'SQL'
DO $$
DECLARE
    invalid_column_count INTEGER;
BEGIN
    SELECT count(*) INTO invalid_column_count
    FROM information_schema.columns
    WHERE table_schema = 'public'
      AND (
        (table_name = 'servers' AND column_name IN ('owner_username', 'created_by', 'updated_by', 'deleted_by'))
        OR (table_name = 'channels' AND column_name IN ('created_by', 'updated_by', 'deleted_by'))
        OR (table_name = 'server_invitations' AND column_name = 'created_by')
        OR (table_name = 'server_members' AND column_name = 'username')
      )
      AND (data_type <> 'character varying' OR character_maximum_length <> 22);

    IF invalid_column_count <> 0 THEN
        RAISE EXCEPTION 'Username reference columns do not match VARCHAR(22)';
    END IF;

    IF EXISTS (
        SELECT 1
        FROM information_schema.columns
        WHERE table_schema = 'public'
          AND ((table_name = 'servers' AND column_name = 'owner_id')
            OR (table_name = 'server_members' AND column_name = 'user_id'))
    ) THEN
        RAISE EXCEPTION 'Legacy UUID identity columns remain';
    END IF;

    IF NOT EXISTS (
        SELECT 1 FROM pg_indexes
        WHERE schemaname = 'public'
          AND tablename = 'server_members'
          AND indexname = 'idx_server_members_username'
    ) THEN
        RAISE EXCEPTION 'Username membership index is missing';
    END IF;
END $$;

INSERT INTO categories (description) VALUES ('general');

INSERT INTO servers (
    name, owner_username, created_by, created_at, updated_by, updated_at
) VALUES (
    'Migration community', 'mateo', 'mateo', now(), 'mateo', now()
) RETURNING server_id \gset

INSERT INTO channels (
    server_id, name, type, created_by, created_at, updated_by, updated_at
) VALUES (
    :'server_id', 'general', 'TEXT', 'mateo', now(), 'mateo', now()
);

INSERT INTO server_members (server_id, username, joined_at)
VALUES (:'server_id', 'mateo', now());

INSERT INTO server_invitations (
    server_id, token_hash, created_by, created_at
) VALUES (
    :'server_id', repeat('a', 64), 'mateo', now()
);
SQL

if run_sql <<'SQL'
INSERT INTO server_members (server_id, username, joined_at)
SELECT server_id, 'Mateo', now() FROM servers LIMIT 1;
SQL
then
    echo 'Expected a noncanonical username to violate its check constraint' >&2
    exit 1
fi

echo 'Username migrations V1 through V4 passed on PostgreSQL'
