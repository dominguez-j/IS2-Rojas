package com.discordia.server.adapter.in.messaging;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

import com.discordia.server.application.command.emoji.ApplyEmojiValidationCommand;
import com.discordia.server.application.service.ServerEmojiApplicationService;
import java.nio.charset.StandardCharsets;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.amqp.AmqpRejectAndDontRequeueException;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.core.MessageProperties;
import tools.jackson.databind.json.JsonMapper;

class EmojiValidationListenerTest {

  private static final UUID ID = UUID.fromString("9c7a6b5d-4936-4a28-9e39-0519a6d2b42a");

  private final ServerEmojiApplicationService emojis = mock(ServerEmojiApplicationService.class);
  private final EmojiValidationListener listener =
      new EmojiValidationListener(emojis, JsonMapper.builder().build());

  @Test
  void appliesAnApprovalWithTheValidatedImage() {
    listener.onValidation(
        message(
            """
            {"event_id":"e","event_type":"EmojiValidationCompleted.v1","upload_id":"%s",
             "outcome":"APPROVED","validated_object":"emojis/%s","content_type":"image/gif",
             "size_bytes":4096,"reason":null}
            """
                .formatted(ID, ID)));

    verify(emojis)
        .applyValidation(
            new ApplyEmojiValidationCommand(ID, true, "emojis/" + ID, "image/gif", 4096, null));
  }

  @Test
  void appliesARejectionWithItsReason() {
    var command =
        listener.decode(
            """
            {"event_type":"EmojiValidationCompleted.v1","upload_id":"%s","outcome":"REJECTED",
             "reason":"INVALID_IMAGE_FORMAT"}
            """
                .formatted(ID)
                .getBytes(StandardCharsets.UTF_8));

    assertThat(command.approved()).isFalse();
    assertThat(command.reason()).isEqualTo("INVALID_IMAGE_FORMAT");
  }

  @Test
  void sendsMalformedOrForeignEventsToTheDeadLetterQueue() {
    for (String body :
        new String[] {
          "not json",
          "{\"event_type\":\"AvatarValidationCompleted.v1\",\"upload_id\":\"" + ID + "\"}",
          "{\"event_type\":\"EmojiValidationCompleted.v1\",\"upload_id\":\"x\",\"outcome\":\"APPROVED\"}",
          "{\"event_type\":\"EmojiValidationCompleted.v1\",\"upload_id\":\""
              + ID
              + "\",\"outcome\":\"APPROVED\"}",
          "{\"event_type\":\"EmojiValidationCompleted.v1\",\"upload_id\":\""
              + ID
              + "\",\"outcome\":\"MAYBE\"}"
        }) {
      assertThatThrownBy(() -> listener.decode(body.getBytes(StandardCharsets.UTF_8)))
          .isInstanceOf(AmqpRejectAndDontRequeueException.class);
    }
  }

  private static Message message(String body) {
    return new Message(body.getBytes(StandardCharsets.UTF_8), new MessageProperties());
  }
}
