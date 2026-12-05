package com.discordia.server.application.port.in.emoji;

public interface RetryEmojiFileDeletionsUseCase {
  /** Vuelve a pedir un lote de bajas que no se confirmaron a tiempo; devuelve cuántas pidió. */
  int execute();
}
