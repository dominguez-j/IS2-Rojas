package com.discordia.voice.domain.exception;

/**
 * La operación no corresponde al estado actual de la llamada, o alguno de los participantes ya está
 * en otra llamada.
 */
public class CallConflictException extends RuntimeException {

  public CallConflictException(String message) {
    super(message);
  }
}
