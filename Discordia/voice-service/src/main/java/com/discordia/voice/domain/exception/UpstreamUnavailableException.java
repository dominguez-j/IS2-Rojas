package com.discordia.voice.domain.exception;

/** server-service o LiveKit no respondieron, o respondieron con un error inesperado. */
public class UpstreamUnavailableException extends RuntimeException {

  public UpstreamUnavailableException(String message, Throwable cause) {
    super(message, cause);
  }
}
