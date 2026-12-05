package com.discordia.server.adapter.in.messaging;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

import com.discordia.server.application.command.icon.ApplyServerIconThumbnailCommand;
import com.discordia.server.application.command.icon.ApplyServerIconValidationCommand;
import com.discordia.server.application.command.icon.ConfirmServerIconFileDeletionCommand;
import com.discordia.server.application.service.ServerIconApplicationService;
import java.nio.charset.StandardCharsets;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.amqp.AmqpRejectAndDontRequeueException;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.core.MessageProperties;
import tools.jackson.databind.json.JsonMapper;

class ServerIconListenersTest {

  private static final UUID ID = UUID.fromString("9c7a6b5d-4936-4a28-9e39-0519a6d2b42a");
  private static final UUID DELETION = UUID.fromString("1c7a6b5d-4936-4a28-9e39-0519a6d2b42a");

  private final ServerIconApplicationService icons = mock(ServerIconApplicationService.class);
  private final ServerIconValidationListener validation =
      new ServerIconValidationListener(icons, JsonMapper.builder().build());
  private final ServerIconThumbnailListener thumbnail =
      new ServerIconThumbnailListener(icons, JsonMapper.builder().build());
  private final ServerIconFileDeletionListener deletion =
      new ServerIconFileDeletionListener(icons, JsonMapper.builder().build());

  @Test
  void appliesApprovalsAndRejections() {
    validation.onValidation(
        message(
            """
            {"event_type":"ServerIconValidationCompleted.v1","upload_id":"%s","outcome":"APPROVED",
             "validated_object":"server-icons/%s","content_type":"image/png","size_bytes":4096}
            """
                .formatted(ID, ID)));
    validation.onValidation(
        message(
            """
            {"event_type":"ServerIconValidationCompleted.v1","upload_id":"%s","outcome":"REJECTED",
             "reason":"INVALID_IMAGE"}
            """
                .formatted(ID)));

    verify(icons)
        .applyValidation(
            new ApplyServerIconValidationCommand(
                ID, true, "server-icons/" + ID, "image/png", 4096, null));
    verify(icons)
        .applyValidation(
            new ApplyServerIconValidationCommand(ID, false, null, null, 0, "INVALID_IMAGE"));
  }

  @Test
  void appliesAvailableAndFailedThumbnails() {
    thumbnail.onThumbnail(
        message(
            """
            {"event_type":"ServerIconThumbnailCompleted.v1","upload_id":"%s","outcome":"AVAILABLE",
             "thumbnail_object":"thumbnails/%s.webp"}
            """
                .formatted(ID, ID)));
    thumbnail.onThumbnail(
        message(
            """
            {"event_type":"ServerIconThumbnailCompleted.v1","upload_id":"%s","outcome":"FAILED",
             "reason":"INVALID_OUTPUT"}
            """
                .formatted(ID)));

    verify(icons)
        .applyThumbnail(
            new ApplyServerIconThumbnailCommand(ID, true, "thumbnails/" + ID + ".webp"));
    verify(icons).applyThumbnail(new ApplyServerIconThumbnailCommand(ID, false, null));
  }

  @Test
  void confirmsCompletedDeletions() {
    deletion.onDeletionCompleted(message(deleted("COMPLETED")));

    verify(icons).confirmFileDeletion(new ConfirmServerIconFileDeletionCommand(DELETION, ID, 2));
  }

  @Test
  void sendsMalformedForeignOrUnknownEventsToTheDeadLetterQueue() {
    for (String body :
        new String[] {
          "not json",
          "{\"event_type\":\"EmojiValidationCompleted.v1\",\"upload_id\":\"" + ID + "\"}",
          "{\"event_type\":\"ServerIconValidationCompleted.v1\",\"upload_id\":\""
              + ID
              + "\",\"outcome\":\"APPROVED\"}",
          "{\"event_type\":\"ServerIconValidationCompleted.v1\",\"upload_id\":\""
              + ID
              + "\",\"outcome\":\"MAYBE\"}"
        }) {
      assertThatThrownBy(() -> validation.onValidation(message(body)))
          .isInstanceOf(AmqpRejectAndDontRequeueException.class);
    }
    for (String body :
        new String[] {
          "not json",
          "{\"event_type\":\"AvatarThumbnailCompleted.v1\",\"upload_id\":\"" + ID + "\"}",
          "{\"event_type\":\"ServerIconThumbnailCompleted.v1\",\"upload_id\":\""
              + ID
              + "\",\"outcome\":\"AVAILABLE\"}",
          "{\"event_type\":\"ServerIconThumbnailCompleted.v1\",\"upload_id\":\""
              + ID
              + "\",\"outcome\":\"MAYBE\"}"
        }) {
      assertThatThrownBy(() -> thumbnail.onThumbnail(message(body)))
          .isInstanceOf(AmqpRejectAndDontRequeueException.class);
    }
    assertThatThrownBy(() -> deletion.onDeletionCompleted(message(deleted("FAILED"))))
        .isInstanceOf(AmqpRejectAndDontRequeueException.class);

    doThrow(new IllegalArgumentException("unknown")).when(icons).confirmFileDeletion(any());
    assertThatThrownBy(() -> deletion.onDeletionCompleted(message(deleted("COMPLETED"))))
        .isInstanceOf(AmqpRejectAndDontRequeueException.class);
  }

  private static String deleted(String outcome) {
    return """
        {"event_type":"ServerIconObjectsDeletionCompleted.v1","deletion_id":"%s",
         "upload_id":"%s","request_no":2,"outcome":"%s"}
        """
        .formatted(DELETION, ID, outcome);
  }

  private static Message message(String body) {
    return new Message(body.getBytes(StandardCharsets.UTF_8), new MessageProperties());
  }
}
