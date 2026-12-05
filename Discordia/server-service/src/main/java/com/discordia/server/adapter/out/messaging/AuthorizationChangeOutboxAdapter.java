package com.discordia.server.adapter.out.messaging;

import com.discordia.server.adapter.out.persistence.outbox.OutboxEventEntity;
import com.discordia.server.adapter.out.persistence.outbox.OutboxEventRepository;
import com.discordia.server.application.event.AuthorizationChangeReason;
import com.discordia.server.application.port.out.AuthorizationChangeEventPort;
import com.discordia.server.application.port.out.PushPermissionChanges;
import com.discordia.server.configuration.AuthorizationEventsProperties;
import java.time.Clock;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Component;
import tools.jackson.databind.ObjectMapper;

/**
 * Anota el aviso de autorización en el outbox para publicarlo después del commit.
 *
 * <p>Messaging lo usa solo para invalidar su caché; la decisión de permisos sigue siendo la
 * consulta HTTP interna. Si el evento se pierde, el TTL de la caché acota la inconsistencia.
 */
@Component
@RequiredArgsConstructor
public final class AuthorizationChangeOutboxAdapter implements AuthorizationChangeEventPort {
  private static final String EVENT_TYPE = "ServerAuthorizationChanged.v1";
  private static final String TYPE = "server.authorization.changed";
  private static final int VERSION = 1;

  private final OutboxEventRepository outbox;
  private final ObjectMapper json;
  private final Clock clock;
  private final ObjectProvider<PushPermissionChanges> permissionChanges;
  private final AuthorizationEventsProperties events;

  @Override
  public void authorizationChanged(
      UUID serverId,
      List<UUID> channelIds,
      List<String> usernames,
      AuthorizationChangeReason reason) {
    UUID eventId = UUID.randomUUID();
    var occurredAt = clock.instant();
    Map<String, Object> body = new LinkedHashMap<>();
    body.put("eventId", eventId);
    body.put("type", TYPE);
    body.put("version", VERSION);
    body.put("occurredAt", occurredAt.toString());
    body.put("serverId", serverId);
    body.put("channelIds", channelIds);
    body.put("usernames", usernames);
    body.put("reason", reason.code());

    OutboxEventEntity event =
        new OutboxEventEntity(
            eventId,
            EVENT_TYPE,
            events.routingKey(),
            json.writeValueAsString(body),
            occurredAt,
            null,
            0,
            null);
    event.setExchangeName(events.exchange());
    outbox.save(event);
    permissionChanges.ifAvailable(
        changes ->
            changes.record(eventId, serverId, channelIds, usernames, reason.code(), occurredAt));
  }
}
