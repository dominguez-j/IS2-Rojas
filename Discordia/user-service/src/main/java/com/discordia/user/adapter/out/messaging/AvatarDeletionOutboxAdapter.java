package com.discordia.user.adapter.out.messaging;

import static com.discordia.user.domain.contract.AvatarContractVault.*;

import com.discordia.user.adapter.out.persistence.entity.avatar.AvatarOutboxEntity;
import com.discordia.user.adapter.out.persistence.repository.avatar.AvatarOutboxRepository;
import com.discordia.user.application.port.out.AvatarDeletionDispatchPort;
import com.discordia.user.configuration.secrets.AvatarConfigVault;
import com.discordia.user.domain.model.AvatarDeletion;
import java.time.Clock;
import java.time.Instant;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import tools.jackson.databind.ObjectMapper;

@Component
@RequiredArgsConstructor
public final class AvatarDeletionOutboxAdapter implements AvatarDeletionDispatchPort {
  private final AvatarOutboxRepository outbox;
  private final ObjectMapper json;
  private final Clock clock;
  private final AvatarConfigVault secrets;

  public void enqueue(AvatarDeletion deletion) {
    var body =
        Map.of(
            EVENT_ID,
            deletion.eventId(),
            EVENT_TYPE,
            DELETION_REQUESTED,
            DELETION_ID,
            deletion.deletionId(),
            REQUEST_NO,
            deletion.requestNumber(),
            UPLOAD_ID,
            deletion.uploadId(),
            REASON,
            deletion.reason(),
            NOT_BEFORE,
            deletion.notBefore().toString());
    var event = new AvatarOutboxEntity();
    event.setEventId(deletion.eventId());
    event.setDeletionId(deletion.deletionId());
    event.setEventType(DELETION_REQUESTED);
    event.setExchangeName(secrets.commandsExchange());
    event.setRoutingKey(secrets.cleanupRoutingKey());
    event.setPayload(json.writeValueAsString(body));
    event.setCreatedAt(clock.instant().truncatedTo(java.time.temporal.ChronoUnit.MICROS));
    event.setNextAttemptAt(event.getCreatedAt());
    outbox.save(event);
  }

  @Override
  public boolean wasRequested(UUID deletionId, long requestNumber) {
    return outbox.requestPayloads(deletionId).stream()
        .map(json::readTree)
        .anyMatch(
            body -> (body.has(REQUEST_NO) ? body.get(REQUEST_NO).asLong() : 1L) == requestNumber);
  }

  public Optional<Instant> publishedAt(UUID eventId) {
    return outbox.findById(eventId).map(AvatarOutboxEntity::getPublishedAt);
  }
}
