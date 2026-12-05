package com.discordia.voice.domain.exception;

/** La conversación directa no existe o el usuario no participa en ella. */
public class ConversationNotFoundException extends RuntimeException {

  public ConversationNotFoundException(String message) {
    super(message);
  }
}
