package com.discordia.server.adapter.out.persistence.permissions;

import com.discordia.server.application.service.PushPermissionRetry;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
@RequiredArgsConstructor
@ConditionalOnProperty(prefix = "push-permissions", name = "v2-enabled", havingValue = "true")
public class PostgresPushPermissionDelivery {
  private final JdbcClient jdbc;

  public record Dispatch(
      UUID eventId, UUID leaseToken, long generation, int attempt, String json) {}

  public Optional<Dispatch> claim() {
    return claim(null);
  }

  public Optional<Dispatch> claim(OffsetDateTime cutoff) {
    UUID token = UUID.randomUUID();
    return jdbc.sql(
            """
        WITH candidate AS (
            SELECT o.event_id FROM push_permission_obligations o
            JOIN push_permission_delivery_state s ON s.singleton AND s.generation = o.generation
            WHERE o.generation >= 2 AND o.completed_at IS NULL AND o.exhausted_at IS NULL
                AND o.next_attempt_at <= clock_timestamp() AND o.next_attempt_at <= COALESCE(:cutoff, clock_timestamp()) AND o.attempts < :max
                AND (o.lease_until IS NULL OR o.lease_until <= clock_timestamp())
            ORDER BY o.next_attempt_at, o.event_id LIMIT 1 FOR UPDATE OF o SKIP LOCKED
        )
        UPDATE push_permission_obligations o
        SET lease_token = :token, lease_until = clock_timestamp() + interval '30 seconds',
            attempts = o.attempts + 1,
            next_attempt_at = clock_timestamp()
                + LEAST((o.attempts + 1) * :increment, :maxDelay) * interval '1 minute'
        FROM candidate WHERE o.event_id = candidate.event_id
        RETURNING o.event_id, o.generation, o.attempts, CAST(jsonb_build_object(
            'eventId', o.event_id, 'source', 'server', 'type', 'server.authorization.changed',
            'version', 2, 'generation', o.generation, 'serverId', o.server_id,
            'occurredAt', to_char(o.occurred_at AT TIME ZONE 'UTC',
                'YYYY-MM-DD"T"HH24:MI:SS.US"Z"'), 'reason', o.reason,
            'channelIds', o.channel_ids, 'usernames', o.usernames,
            'readerRevision', o.reader_revision, 'membershipRevisions', o.membership_revisions
        ) AS text) AS body
        """)
        .param("max", PushPermissionRetry.MAX_ATTEMPTS)
        .param("cutoff", cutoff, java.sql.Types.TIMESTAMP_WITH_TIMEZONE)
        .param("token", token)
        .param("increment", PushPermissionRetry.INCREMENT_MINUTES)
        .param("maxDelay", PushPermissionRetry.MAX_DELAY_MINUTES)
        .query(
            (row, index) ->
                new Dispatch(
                    row.getObject("event_id", UUID.class),
                    token,
                    row.getLong("generation"),
                    row.getInt("attempts"),
                    row.getString("body")))
        .optional();
  }

  public void release(Dispatch dispatch, String error) {
    jdbc.sql(
            """
        UPDATE push_permission_obligations
        SET lease_token = NULL, lease_until = NULL, last_error = :error
        WHERE event_id = :id AND lease_token = :token
        """)
        .param("id", dispatch.eventId())
        .param("token", dispatch.leaseToken())
        .param("error", error, java.sql.Types.VARCHAR)
        .update();
  }

  public boolean acknowledge(UUID event, long generation) {
    return jdbc.sql(
                """
        UPDATE push_permission_obligations
        SET completed_at = clock_timestamp(), last_error = NULL, lease_token = NULL, lease_until = NULL
        WHERE event_id = :id AND generation = :generation AND attempts > 0
            AND completed_at IS NULL
        """)
            .param("id", event)
            .param("generation", generation)
            .update()
        == 1;
  }

  public List<UUID> exhaustDue() {
    return jdbc.sql(
            """
        WITH due AS (
            SELECT o.event_id FROM push_permission_obligations o
            JOIN push_permission_delivery_state s ON s.singleton AND s.generation = o.generation
            WHERE o.completed_at IS NULL AND o.exhausted_at IS NULL AND o.attempts = :max
                AND o.next_attempt_at <= clock_timestamp()
            ORDER BY o.next_attempt_at, o.event_id LIMIT 50 FOR UPDATE OF o SKIP LOCKED
        )
        UPDATE push_permission_obligations o SET exhausted_at = clock_timestamp()
        FROM due WHERE o.event_id = due.event_id RETURNING o.event_id
        """)
        .param("max", PushPermissionRetry.MAX_ATTEMPTS)
        .query(UUID.class)
        .list();
  }

  public Optional<Instant> nextDue() {
    return jdbc.sql(
            """
        SELECT GREATEST(o.next_attempt_at, COALESCE(o.lease_until, o.next_attempt_at))
        FROM push_permission_obligations o
        JOIN push_permission_delivery_state s ON s.singleton AND s.generation = o.generation
        WHERE o.generation >= 2 AND o.completed_at IS NULL AND o.exhausted_at IS NULL
        ORDER BY 1 LIMIT 1
        """)
        .query(OffsetDateTime.class)
        .optional()
        .map(OffsetDateTime::toInstant);
  }
}
