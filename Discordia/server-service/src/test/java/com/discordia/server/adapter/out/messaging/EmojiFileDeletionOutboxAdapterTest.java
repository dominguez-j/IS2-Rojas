package com.discordia.server.adapter.out.messaging;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

import com.discordia.server.adapter.out.persistence.outbox.OutboxEventEntity;
import com.discordia.server.adapter.out.persistence.outbox.OutboxEventRepository;
import com.discordia.server.configuration.EmojiDeletionProperties;
import com.discordia.server.domain.model.EmojiFileDeletion;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import tools.jackson.databind.ObjectMapper;

class EmojiFileDeletionOutboxAdapterTest {

  private static final Instant NOW = Instant.parse("2026-11-12T12:00:00Z");

  @Test
  void enqueuesExactlyTheSevenFieldsThatTheImageServiceAccepts() {
    var repository = mock(OutboxEventRepository.class);
    var json = new ObjectMapper();
    var adapter =
        new EmojiFileDeletionOutboxAdapter(
            repository,
            json,
            Clock.fixed(NOW, ZoneOffset.UTC),
            new EmojiDeletionProperties(null, null, null, null, null));
    var deletion =
        new EmojiFileDeletion(
            UUID.randomUUID(),
            UUID.randomUUID(),
            UUID.randomUUID(),
            "SERVER_DELETED",
            Instant.parse("2026-11-12T12:11:00.123456Z"),
            2,
            NOW,
            null);

    adapter.request(deletion);

    ArgumentCaptor<OutboxEventEntity> event = ArgumentCaptor.forClass(OutboxEventEntity.class);
    verify(repository).save(event.capture());
    var saved = event.getValue();
    assertThat(saved.getEventType()).isEqualTo("EmojiObjectsDeletionRequested.v1");
    assertThat(saved.getExchangeName()).isEqualTo("emoji.commands");
    assertThat(saved.getRoutingKey()).isEqualTo("emoji.delete.v1");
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
    assertThat(body.path("deletion_id").asString()).isEqualTo(deletion.deletionId().toString());
    assertThat(body.path("upload_id").asString()).isEqualTo(deletion.emojiId().toString());
    assertThat(body.path("request_no").isIntegralNumber()).isTrue();
    assertThat(body.path("request_no").asLong()).isEqualTo(2);
    assertThat(body.path("reason").asString()).isEqualTo("SERVER_DELETED");
    assertThat(body.path("not_before").asString()).isEqualTo("2026-11-12T12:11:00.123456Z");
  }
}
