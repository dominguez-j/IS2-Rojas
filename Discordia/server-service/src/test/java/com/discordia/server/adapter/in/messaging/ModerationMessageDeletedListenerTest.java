package com.discordia.server.adapter.in.messaging;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

import com.discordia.server.application.port.out.ModerationAuditLoggerPort;
import com.discordia.server.domain.model.ModerationAction;
import com.discordia.server.domain.model.ModerationAuditEntry;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.amqp.AmqpRejectAndDontRequeueException;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.core.MessageProperties;
import tools.jackson.databind.json.JsonMapper;

class ModerationMessageDeletedListenerTest {

  private static final UUID SERVER_ID = UUID.fromString("00000000-0000-0000-0000-000000000100");
  private static final UUID CHANNEL_ID = UUID.fromString("00000000-0000-0000-0000-000000000200");
  private static final UUID MESSAGE_ID = UUID.fromString("00000000-0000-0000-0000-000000000300");

  private final ModerationAuditLoggerPort audit = mock(ModerationAuditLoggerPort.class);
  private final ModerationMessageDeletedListener listener =
      new ModerationMessageDeletedListener(audit, JsonMapper.builder().build());

  @Test
  void logsTheMessageDeletionAuditEntry() {
    listener.onMessageDeleted(
        message(
            "{\"eventId\":\"e1\",\"type\":\"moderation.message_deleted\",\"serverId\":\""
                + SERVER_ID
                + "\",\"channelId\":\""
                + CHANNEL_ID
                + "\",\"messageId\":\""
                + MESSAGE_ID
                + "\",\"deletedBy\":\"mateo\","
                + "\"occurredAt\":\"2026-10-09T12:01:00Z\"}"));

    ArgumentCaptor<ModerationAuditEntry> captor =
        ArgumentCaptor.forClass(ModerationAuditEntry.class);
    verify(audit).log(captor.capture());
    ModerationAuditEntry entry = captor.getValue();
    assertThat(entry.serverId()).isEqualTo(SERVER_ID);
    assertThat(entry.actor()).isEqualTo("mateo");
    assertThat(entry.action()).isEqualTo(ModerationAction.MESSAGE_DELETED);
    assertThat(entry.channelId()).isEqualTo(CHANNEL_ID);
    assertThat(entry.messageId()).isEqualTo(MESSAGE_ID);
    assertThat(entry.createdAt()).isEqualTo(Instant.parse("2026-10-09T12:01:00Z"));
  }

  @Test
  void sendsMalformedOrForeignEventsToTheDeadLetterQueue() {
    for (String body :
        new String[] {
          "not json",
          "{\"type\":\"message.deleted\",\"serverId\":\"" + SERVER_ID + "\"}",
          "{\"type\":\"moderation.message_deleted\",\"serverId\":\"x\",\"channelId\":\""
              + CHANNEL_ID
              + "\",\"messageId\":\""
              + MESSAGE_ID
              + "\",\"deletedBy\":\"mateo\",\"occurredAt\":\"2026-10-09T12:01:00Z\"}",
          "{\"type\":\"moderation.message_deleted\",\"serverId\":\""
              + SERVER_ID
              + "\",\"channelId\":\""
              + CHANNEL_ID
              + "\",\"messageId\":\""
              + MESSAGE_ID
              + "\",\"occurredAt\":\"2026-10-09T12:01:00Z\"}",
          "{\"type\":\"moderation.message_deleted\",\"serverId\":\""
              + SERVER_ID
              + "\",\"channelId\":\""
              + CHANNEL_ID
              + "\",\"messageId\":\""
              + MESSAGE_ID
              + "\",\"deletedBy\":\"ab\",\"occurredAt\":\"2026-10-09T12:01:00Z\"}",
          "{\"type\":\"moderation.message_deleted\",\"serverId\":\""
              + SERVER_ID
              + "\",\"channelId\":\""
              + CHANNEL_ID
              + "\",\"messageId\":\""
              + MESSAGE_ID
              + "\",\"deletedBy\":\"mateo\",\"occurredAt\":\"no-fecha\"}"
        }) {
      assertThatThrownBy(() -> listener.decode(body.getBytes(StandardCharsets.UTF_8)))
          .isInstanceOf(AmqpRejectAndDontRequeueException.class);
    }
  }

  private static Message message(String body) {
    return new Message(body.getBytes(StandardCharsets.UTF_8), new MessageProperties());
  }
}
