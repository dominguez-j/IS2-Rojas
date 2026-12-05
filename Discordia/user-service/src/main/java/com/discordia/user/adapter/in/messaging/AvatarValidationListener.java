package com.discordia.user.adapter.in.messaging;

import com.discordia.user.application.command.processavatarvalidation.ProcessAvatarValidationCommandHandler;
import com.discordia.user.domain.exception.InvalidAvatarContentTypeException;
import com.discordia.user.domain.exception.InvalidAvatarValidationException;
import com.discordia.user.domain.exception.ProfileNotFoundException;
import jakarta.validation.Validator;
import lombok.RequiredArgsConstructor;
import org.springframework.amqp.AmqpRejectAndDontRequeueException;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.stereotype.Component;
import tools.jackson.databind.ObjectMapper;

@Component
@RequiredArgsConstructor
public final class AvatarValidationListener {
  private final ObjectMapper json;
  private final Validator validator;
  private final ProcessAvatarValidationCommandHandler handler;

  @RabbitListener(
      queues = "#{@avatarConfigVault.validationQueue()}",
      autoStartup = "#{@avatarConfigVault.listenerEnabled()}",
      containerFactory = "avatarListenerFactory")
  public void onValidation(Message message) {
    AvatarValidationEvent event;
    try {
      if (message.getBody().length
          > com.discordia.user.domain.contract.AvatarContractVault.MAX_MESSAGE_BYTES)
        throw new IllegalArgumentException("Event exceeds size limit");
      event = json.readValue(message.getBody(), AvatarValidationEvent.class);
      if (event == null || !validator.validate(event).isEmpty())
        throw new IllegalArgumentException("Invalid event schema");
    } catch (RuntimeException exception) {
      throw new AmqpRejectAndDontRequeueException("Invalid avatar validation event", exception);
    }
    try {
      handler.handle(event.toCommand());
    } catch (InvalidAvatarValidationException
        | InvalidAvatarContentTypeException
        | ProfileNotFoundException exception) {
      throw new AmqpRejectAndDontRequeueException("Avatar validation cannot be applied", exception);
    }
  }
}
