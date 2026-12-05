package com.discordia.server.adapter.out.persistence.permissions;

import com.discordia.server.application.event.PushPermissionsPending;
import com.discordia.server.application.port.out.PushPermissionChanges;
import com.discordia.server.application.port.out.PushPermissionRevisionReader;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.ObjectMapper;

@Component
@RequiredArgsConstructor
@ConditionalOnProperty(prefix = "push-permissions", name = "v2-enabled", havingValue = "true")
public class PostgresPushPermissionChanges
    implements PushPermissionChanges, PushPermissionRevisionReader {
  private static final Set<String> MEMBERSHIP_REASONS =
      Set.of(
          "member_joined",
          "member_left",
          "member_kicked",
          "member_banned",
          "member_unbanned",
          "server_created",
          "server_deleted");

  private final JdbcClient jdbc;
  private final ObjectMapper json;
  private final ApplicationEventPublisher events;

  @Override
  @Transactional(propagation = Propagation.MANDATORY)
  public void record(
      UUID eventId,
      UUID serverId,
      List<UUID> channelIds,
      List<String> usernames,
      String reason,
      Instant occurredAt) {
    long generation =
        jdbc.sql("SELECT generation FROM push_permission_delivery_state WHERE singleton FOR SHARE")
            .query(Long.class)
            .single();
    long readerRevision = bump("readers", serverId.toString());
    var membershipRevisions = new LinkedHashMap<String, Long>();
    if (MEMBERSHIP_REASONS.contains(reason)) {
      usernames.stream()
          .distinct()
          .sorted()
          .forEach(username -> membershipRevisions.put(username, bump("memberships", username)));
    }
    jdbc.sql(
            """
        INSERT INTO push_permission_obligations (
            event_id, server_id, occurred_at, reason, channel_ids, usernames,
            reader_revision, membership_revisions, generation, next_attempt_at
        )
        VALUES (:event, :server, :occurred, :reason, CAST(:channels AS jsonb), CAST(:users AS jsonb),
            :revision, CAST(:memberships AS jsonb), :generation, clock_timestamp())
        """)
        .param("event", eventId)
        .param("generation", generation)
        .param("server", serverId)
        .param("occurred", occurredAt.atOffset(ZoneOffset.UTC))
        .param("reason", reason)
        .param("channels", json.writeValueAsString(channelIds))
        .param("users", json.writeValueAsString(usernames))
        .param("revision", readerRevision)
        .param("memberships", json.writeValueAsString(membershipRevisions))
        .update();
    events.publishEvent(PushPermissionsPending.INSTANCE);
  }

  @Override
  public long generation() {
    return jdbc.sql("SELECT generation FROM push_permission_delivery_state WHERE singleton")
        .query(Long.class)
        .single();
  }

  @Override
  public long readersRevision(UUID serverId) {
    return revision("readers", serverId.toString());
  }

  @Override
  public long membershipsRevision(String username) {
    return revision("memberships", username);
  }

  private long revision(String kind, String scope) {
    return jdbc.sql(
            """
        SELECT revision FROM push_permission_revisions WHERE scope_kind = :kind AND scope_id = :scope
        """)
        .param("kind", kind)
        .param("scope", scope)
        .query(Long.class)
        .optional()
        .orElse(0L);
  }

  private long bump(String kind, String scope) {
    return jdbc.sql(
            """
        INSERT INTO push_permission_revisions (scope_kind, scope_id, revision)
        VALUES (:kind, :scope, 1)
        ON CONFLICT (scope_kind, scope_id) DO UPDATE
        SET revision = push_permission_revisions.revision + 1
        RETURNING revision
        """)
        .param("kind", kind)
        .param("scope", scope)
        .query(Long.class)
        .single();
  }
}
