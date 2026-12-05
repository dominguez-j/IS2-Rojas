package com.discordia.server.application.usecase.emoji;

import com.discordia.server.application.command.emoji.ApplyEmojiValidationCommand;
import com.discordia.server.application.port.in.emoji.ApplyEmojiValidationUseCase;
import com.discordia.server.application.port.out.ServerEmojiRepositoryPort;
import org.springframework.stereotype.Service;

/**
 * Aplica el resultado del servicio de imágenes. Solo un emoji pendiente cambia de estado: un
 * reenvío del mismo evento, o un resultado que llega después de que el emoji venció, no tiene
 * efecto. Eso vuelve idempotente el consumo sin guardar los ids de los eventos procesados.
 */
@Service
public class ApplyEmojiValidationService implements ApplyEmojiValidationUseCase {

  private final ServerEmojiRepositoryPort emojis;
  private final EmojiFileCleanup fileCleanup;

  public ApplyEmojiValidationService(
      ServerEmojiRepositoryPort emojis, EmojiFileCleanup fileCleanup) {
    this.emojis = emojis;
    this.fileCleanup = fileCleanup;
  }

  @Override
  public void execute(ApplyEmojiValidationCommand command) {
    emojis
        .findByIdForUpdate(command.emojiId())
        .filter(emoji -> emoji.isPending())
        .ifPresent(
            emoji -> {
              if (command.approved()) {
                emojis.save(
                    emoji.approve(
                        command.validatedObject(), command.contentType(), command.sizeBytes()));
                return;
              }
              // El archivo rechazado queda en el bucket pendiente: se pide borrarlo.
              fileCleanup.request(
                  emojis.save(emoji.reject(command.reason())), EmojiFileCleanup.REJECTED);
            });
  }
}
