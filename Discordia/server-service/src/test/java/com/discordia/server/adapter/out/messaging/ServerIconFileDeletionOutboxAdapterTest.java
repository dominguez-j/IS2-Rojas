package com.discordia.server.adapter.out.messaging;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

import com.discordia.server.adapter.out.persistence.outbox.OutboxEventEntity;
import com.discordia.server.adapter.out.persistence.outbox.OutboxEventRepository;
import com.discordia.server.configuration.ServerIconMessagingProperties;
import com.discordia.server.domain.model.ServerIconFileDeletion;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import tools.jackson.databind.ObjectMapper;

class ServerIconFileDeletionOutboxAdapterTest {

  private static final Instant NOW = Instant.parse("2026-11-21T12:00:00Z");

  @Test
  void enqueuesExactlyTheSevenFieldsThatTheImageServiceAccepts() {
    var repository = mock(OutboxEventRepository.class);
    var json = new ObjectMapper();
    var adapter =
        new ServerIconFileDeletionOutboxAdapter(
            repository,
            json,
            Clock.fixed(NOW, ZoneOffset.UTC),
            new ServerIconMessagingProperties(
                null, null, null, null, null, null, null, null, null));
    var deletion =
        new ServerIconFileDeletion(
            UUID.randomUUID(),
            UUID.randomUUID(),
            UUID.randomUUID(),
            "REPLACED",
            Instant.parse("2026-11-21T12:11:00.123456Z"),
            3,
            NOW,
            null);

    adapter.request(deletion);

    ArgumentCaptor<OutboxEventEntity> event = ArgumentCaptor.forClass(OutboxEventEntity.class);
    verify(repository).save(event.capture());
    var saved = event.getValue();
    assertThat(saved.getEventType()).isEqualTo("ServerIconObjectsDeletionRequested.v1");
    assertThat(saved.getExchangeName()).isEqualTo("server-icon.commands");
    assertThat(saved.getRoutingKey()).isEqualTo("server-icon.delete.v1");
    var body = json.readTree(saved.getPayload());
    assertThat(body.propertyNames())
        .containsExactlyInAnyOrder(
            "event_id",
            "event_type",
            "deletion_id",
            "request_no",
            "upload_id",
            "reason",
            "not_before");
    assertThat(body.path("event_id").asString()).isEqualTo(saved.getEventId().toString());
    assertThat(body.path("upload_id").asString()).isEqualTo(deletion.uploadId().toString());
    assertThat(body.path("request_no").asLong()).isEqualTo(3);
    assertThat(body.path("reason").asString()).isEqualTo("REPLACED");
    assertThat(body.path("not_before").asString()).isEqualTo("2026-11-21T12:11:00.123456Z");
  }
}
