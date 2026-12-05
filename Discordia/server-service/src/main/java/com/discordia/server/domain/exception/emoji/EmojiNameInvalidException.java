package com.discordia.server.domain.exception.emoji;

/** Nombre de emoji fuera del formato aceptado (largo y caracteres). */
public class EmojiNameInvalidException extends RuntimeException {

  public EmojiNameInvalidException(String message) {
    super(message);
  }
}
