package com.discordia.user.adapter.in.messaging;

import com.discordia.user.application.command.confirmavatardeletion.ConfirmAvatarDeletionCommand;
import com.discordia.user.application.command.confirmavatardeletion.ConfirmAvatarDeletionCommandHandler;
import com.discordia.user.domain.exception.InvalidAvatarValidationException;
import jakarta.validation.Validator;
import lombok.RequiredArgsConstructor;
import org.springframework.amqp.AmqpRejectAndDontRequeueException;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.stereotype.Component;
import tools.jackson.databind.ObjectMapper;

@Component
@RequiredArgsConstructor
public final class AvatarDeletionCompletedListener {
  private final ObjectMapper json;
  private final Validator validator;
  private final ConfirmAvatarDeletionCommandHandler handler;

  @RabbitListener(
      queues = "#{@avatarConfigVault.deletionQueue()}",
      autoStartup = "#{@avatarConfigVault.listenerEnabled()}",
      containerFactory = "avatarListenerFactory")
  public void onCompleted(Message message) {
    ConfirmAvatarDeletionCommand command;
    try {
      if (message.getBody().length
          > com.discordia.user.domain.contract.AvatarContractVault.MAX_MESSAGE_BYTES)
        throw new IllegalArgumentException("Event exceeds size limit");
      var envelope = json.readTree(message.getBody());
      if (!envelope.isObject()
          || envelope.size()
              != com.discordia.user.domain.contract.AvatarContractVault
                  .DELETION_CONFIRMATION_FIELD_COUNT)
        throw new IllegalArgumentException("Invalid deletion confirmation fields");
      var number = envelope.get(com.discordia.user.domain.contract.AvatarContractVault.REQUEST_NO);
      if (number == null
          || !number.isIntegralNumber()
          || !number.canConvertToLong()
          || number.asLong() < 1)
        throw new IllegalArgumentException("Invalid deletion request number");
      var event = json.readValue(message.getBody(), AvatarDeletionCompletedEvent.class);
      if (event == null || !validator.validate(event).isEmpty())
        throw new IllegalArgumentException("Invalid deletion confirmation schema");
      command = event.toCommand();
    } catch (RuntimeException exception) {
      throw new AmqpRejectAndDontRequeueException(
          "Invalid avatar deletion confirmation", exception);
    }
    try {
      handler.handle(command);
    } catch (InvalidAvatarValidationException exception) {
      throw new AmqpRejectAndDontRequeueException(
          "Deletion confirmation cannot be applied", exception);
    }
  }
}
