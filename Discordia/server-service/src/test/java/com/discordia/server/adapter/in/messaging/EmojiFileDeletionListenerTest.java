package com.discordia.server.adapter.in.messaging;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

import com.discordia.server.application.command.emoji.ConfirmEmojiFileDeletionCommand;
import com.discordia.server.application.service.ServerEmojiApplicationService;
import java.nio.charset.StandardCharsets;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.amqp.AmqpRejectAndDontRequeueException;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.core.MessageProperties;
import tools.jackson.databind.json.JsonMapper;

class EmojiFileDeletionListenerTest {

  private static final UUID DELETION = UUID.fromString("f7621876-d288-4dd9-938b-d945cb26e052");
  private static final UUID EMOJI = UUID.fromString("9c7a6b5d-4936-4a28-9e39-0519a6d2b42a");

  private final ServerEmojiApplicationService emojis = mock(ServerEmojiApplicationService.class);
  private final EmojiFileDeletionListener listener =
      new EmojiFileDeletionListener(emojis, JsonMapper.builder().build());

  @Test
  void confirmsTheDeletionWithItsNumber() {
    listener.onDeletionCompleted(completed("EmojiObjectsDeletionCompleted.v1", "COMPLETED"));

    verify(emojis).confirmFileDeletion(new ConfirmEmojiFileDeletionCommand(DELETION, EMOJI, 3));
  }

  @Test
  void sendsMalformedOrForeignEventsToTheDeadLetterQueue() {
    for (var message :
        new Message[] {
          completed("AvatarObjectsDeletionCompleted.v2", "COMPLETED"),
          completed("EmojiObjectsDeletionCompleted.v1", "FAILED"),
          message("not json")
        }) {
      assertThatThrownBy(() -> listener.onDeletionCompleted(message))
          .isInstanceOf(AmqpRejectAndDontRequeueException.class);
    }
    verify(emojis, never()).confirmFileDeletion(any());
  }

  @Test
  void sendsAConfirmationOfAnUnknownDeletionToTheDeadLetterQueue() {
    doThrow(new IllegalArgumentException("unknown")).when(emojis).confirmFileDeletion(any());

    assertThatThrownBy(
            () ->
                listener.onDeletionCompleted(
                    completed("EmojiObjectsDeletionCompleted.v1", "COMPLETED")))
        .isInstanceOf(AmqpRejectAndDontRequeueException.class);
  }

  @Test
  void aTechnicalFailureIsRetriedInsteadOfDeadLettered() {
    doThrow(new IllegalStateException("database down")).when(emojis).confirmFileDeletion(any());

    assertThatThrownBy(
            () ->
                listener.onDeletionCompleted(
                    completed("EmojiObjectsDeletionCompleted.v1", "COMPLETED")))
        .isInstanceOf(IllegalStateException.class);
  }

  private static Message completed(String type, String outcome) {
    return message(
        """
        {"event_id":"d8118b8a-2c0b-4aec-a55e-2fcfdcdfa62e","event_type":"%s",
         "deletion_id":"%s","upload_id":"%s","request_no":3,"outcome":"%s",
         "completed_at":"2026-11-12T12:11:03Z"}
        """
            .formatted(type, DELETION, EMOJI, outcome));
  }

  private static Message message(String body) {
    return new Message(body.getBytes(StandardCharsets.UTF_8), new MessageProperties());
  }
}
