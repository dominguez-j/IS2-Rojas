package com.discordia.server.application.port.in.emoji;

public interface ExpireEmojiUploadsUseCase {
  /** Vence un lote de pendientes cuyo archivo no llegó; devuelve cuántos venció. */
  int execute();
}
