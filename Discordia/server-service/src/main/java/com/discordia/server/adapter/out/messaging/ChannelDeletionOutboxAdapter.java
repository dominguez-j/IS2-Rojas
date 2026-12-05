package com.discordia.server.adapter.out.messaging;

import com.discordia.server.adapter.out.persistence.outbox.OutboxEventEntity;
import com.discordia.server.adapter.out.persistence.outbox.OutboxEventRepository;
import com.discordia.server.application.port.out.ChannelDeletionEventPort;
import com.discordia.server.application.port.out.PushPermissionChanges;
import com.discordia.server.configuration.ServerEventsProperties;
import java.time.Clock;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Component;
import tools.jackson.databind.ObjectMapper;

@Component
@RequiredArgsConstructor
public final class ChannelDeletionOutboxAdapter implements ChannelDeletionEventPort {
  private static final String EVENT_TYPE = "ChannelDeleted.v1";

  private final OutboxEventRepository outbox;
  private final ObjectMapper json;
  private final Clock clock;
  private final ObjectProvider<PushPermissionChanges> permissionChanges;
  private final ServerEventsProperties events;

  @Override
  public void channelDeleted(UUID channelId, UUID serverId, String deletedBy) {
    UUID eventId = UUID.randomUUID();
    var occurredAt = clock.instant();
    Map<String, Object> body =
        Map.of(
            "eventId", eventId,
            "type", "channel.deleted",
            "channelId", channelId,
            "serverId", serverId,
            "occurredAt", occurredAt.toString(),
            "deletedBy", deletedBy);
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
            changes.record(
                eventId, serverId, List.of(channelId), List.of(), "channel_deleted", occurredAt));
  }
}
