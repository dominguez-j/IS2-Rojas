package com.discordia.voice.domain.exception;

/** La llamada no existe o el usuario no participa en ella. */
public class CallNotFoundException extends RuntimeException {

  public CallNotFoundException(String message) {
    super(message);
  }
}
