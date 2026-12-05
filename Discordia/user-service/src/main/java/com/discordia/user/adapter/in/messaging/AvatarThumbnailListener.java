package com.discordia.user.adapter.in.messaging;

import com.discordia.user.application.command.processavatarthumbnail.ProcessAvatarThumbnailCommand;
import com.discordia.user.application.command.processavatarthumbnail.ProcessAvatarThumbnailCommandHandler;
import com.discordia.user.domain.exception.InvalidAvatarThumbnailException;
import jakarta.validation.Validator;
import lombok.RequiredArgsConstructor;
import org.springframework.amqp.AmqpRejectAndDontRequeueException;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.stereotype.Component;
import tools.jackson.databind.ObjectMapper;

@Component
@RequiredArgsConstructor
public final class AvatarThumbnailListener {
  private final ObjectMapper json;
  private final Validator validator;
  private final ProcessAvatarThumbnailCommandHandler handler;

  @RabbitListener(
      queues = "#{@avatarConfigVault.thumbnailQueue()}",
      autoStartup =
          "#{@avatarConfigVault.listenerEnabled() and @avatarConfigVault.thumbnailEnabled()}",
      containerFactory = "avatarListenerFactory")
  public void onCompleted(Message message) {
    ProcessAvatarThumbnailCommand command;
    try {
      if (message.getBody().length
          > com.discordia.user.domain.contract.AvatarContractVault.MAX_MESSAGE_BYTES)
        throw new IllegalArgumentException("Event exceeds size limit");
      var event = json.readValue(message.getBody(), AvatarThumbnailEvent.class);
      if (event == null || !validator.validate(event).isEmpty())
        throw new IllegalArgumentException("Invalid thumbnail event schema");
      command = event.toCommand();
    } catch (RuntimeException exception) {
      throw new AmqpRejectAndDontRequeueException("Invalid avatar thumbnail event", exception);
    }
    try {
      handler.handle(command);
    } catch (InvalidAvatarThumbnailException exception) {
      throw new AmqpRejectAndDontRequeueException("Avatar thumbnail cannot be applied", exception);
    }
  }
}
