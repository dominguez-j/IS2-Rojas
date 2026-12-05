package com.discordia.server.domain.exception.emoji;

/** No se pudo guardar la imagen en el almacenamiento de objetos o no está configurado. */
public class EmojiStorageUnavailableException extends RuntimeException {

  public EmojiStorageUnavailableException(String message) {
    super(message);
  }

  public EmojiStorageUnavailableException(String message, Throwable cause) {
    super(message, cause);
  }
}
