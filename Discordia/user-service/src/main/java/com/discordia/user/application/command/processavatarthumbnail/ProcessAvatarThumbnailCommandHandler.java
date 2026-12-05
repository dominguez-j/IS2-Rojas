package com.discordia.user.application.command.processavatarthumbnail;

public interface ProcessAvatarThumbnailCommandHandler {
  /** Persiste el resultado terminal o descarta un duplicado, en una transacción corta. */
  void handle(ProcessAvatarThumbnailCommand command);
}
