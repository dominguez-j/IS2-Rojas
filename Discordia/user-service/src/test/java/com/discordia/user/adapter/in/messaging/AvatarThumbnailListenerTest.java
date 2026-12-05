package com.discordia.user.adapter.in.messaging;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

import com.discordia.user.application.command.processavatarthumbnail.ProcessAvatarThumbnailCommand;
import com.discordia.user.application.command.processavatarthumbnail.ProcessAvatarThumbnailCommandHandler;
import com.discordia.user.domain.exception.InvalidAvatarThumbnailException;
import jakarta.validation.Validation;
import java.nio.charset.StandardCharsets;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.amqp.AmqpRejectAndDontRequeueException;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.core.MessageProperties;
import tools.jackson.databind.json.JsonMapper;

class AvatarThumbnailListenerTest {
  private static final String UPLOAD = "9c7a6b5d-4936-4a28-9e39-0519a6d2b42a";
  private static final String AVAILABLE =
      """
      {
        "event_id": "a0251a3d-e109-4f66-9ee5-43e2fa4ba648",
        "event_type": "AvatarThumbnailCompleted.v1",
        "upload_id": "%s",
        "completed_at": "2026-10-30T12:00:03.123456Z",
        "outcome": "AVAILABLE",
        "thumbnail_bucket": "discordia-test-validated",
        "thumbnail_object": "thumbnails/%s.webp",
        "thumbnail_generation": 987654321,
        "content_type": "image/webp",
        "size_bytes": 3844,
        "width": 192,
        "height": 256
      }
      """
          .formatted(UPLOAD, UPLOAD);

  @Test
  void mapsAvailableEventToCommand() {
    var handler = mock(ProcessAvatarThumbnailCommandHandler.class);
    listener(handler).onCompleted(message(AVAILABLE));

    var command = ArgumentCaptor.forClass(ProcessAvatarThumbnailCommand.class);
    verify(handler).handle(command.capture());
    assertThat(command.getValue().uploadId()).isEqualTo(UUID.fromString(UPLOAD));
    assertThat(command.getValue().result().available()).isTrue();
    assertThat(command.getValue().result().output().name())
        .isEqualTo("thumbnails/" + UPLOAD + ".webp");
    assertThat(command.getValue().result().width()).isEqualTo(192);
  }

  @Test
  void rejectsMalformedOversizedAndInconsistentEventsWithoutCallingHandler() {
    var handler = mock(ProcessAvatarThumbnailCommandHandler.class);
    var listener = listener(handler);
    for (String body :
        java.util.List.of(
            "not-json",
            "{}",
            "null",
            AVAILABLE.replace("\"AVAILABLE\"", "\"UNKNOWN\""),
            AVAILABLE.replace("\"thumbnail_object\"", "\"unused\""),
            AVAILABLE.replace("\"image/webp\"", "\"image/png\""),
            AVAILABLE.replace("3844", "300001"),
            "x".repeat(65537))) {
      assertThatThrownBy(() -> listener.onCompleted(message(body)))
          .isInstanceOf(AmqpRejectAndDontRequeueException.class);
    }
    verifyNoInteractions(handler);
  }

  @Test
  void sendsUnknownOrInconsistentUploadsToDeadLetterQueue() {
    var handler = mock(ProcessAvatarThumbnailCommandHandler.class);
    doThrow(new InvalidAvatarThumbnailException("Unknown avatar upload"))
        .when(handler)
        .handle(any());

    assertThatThrownBy(() -> listener(handler).onCompleted(message(AVAILABLE)))
        .isInstanceOf(AmqpRejectAndDontRequeueException.class)
        .hasMessage("Avatar thumbnail cannot be applied");
  }

  private static AvatarThumbnailListener listener(ProcessAvatarThumbnailCommandHandler handler) {
    try (var factory = Validation.buildDefaultValidatorFactory()) {
      return new AvatarThumbnailListener(
          JsonMapper.builder().build(), factory.getValidator(), handler);
    }
  }

  private static Message message(String body) {
    return new Message(body.getBytes(StandardCharsets.UTF_8), new MessageProperties());
  }
}
