package com.discordia.voice.domain.exception;

/** Alguna de las dos partes bloqueó a la otra y no puede iniciarse una llamada. */
public class CallBlockedException extends RuntimeException {

  public CallBlockedException(String message) {
    super(message);
  }
}
