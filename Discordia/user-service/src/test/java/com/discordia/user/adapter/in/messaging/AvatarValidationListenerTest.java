package com.discordia.user.adapter.in.messaging;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

import com.discordia.user.application.command.processavatarvalidation.ProcessAvatarValidationCommandHandler;
import jakarta.validation.Validation;
import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.Test;
import org.springframework.amqp.AmqpRejectAndDontRequeueException;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.core.MessageProperties;
import tools.jackson.databind.json.JsonMapper;

class AvatarValidationListenerTest {
  @Test
  void rejectsMalformedOrOversizedEventsWithoutCallingHandler() {
    var handler = mock(ProcessAvatarValidationCommandHandler.class);
    try (var factory = Validation.buildDefaultValidatorFactory()) {
      var listener =
          new AvatarValidationListener(
              JsonMapper.builder().build(), factory.getValidator(), handler);
      for (String body : java.util.List.of("not-json", "{}", "null", "x".repeat(65537))) {
        assertThatThrownBy(
                () ->
                    listener.onValidation(
                        new Message(
                            body.getBytes(StandardCharsets.UTF_8), new MessageProperties())))
            .isInstanceOf(AmqpRejectAndDontRequeueException.class);
      }
      verifyNoInteractions(handler);
    }
  }
}
