package com.discordia.bis.application.exception;

/** Datos inválidos para reservar una carga o firmar una descarga de avatar. */
public final class InvalidAvatarUrlRequest extends RuntimeException {
  public InvalidAvatarUrlRequest() {
    super("Avatar URL request is invalid");
  }

  public InvalidAvatarUrlRequest(Throwable cause) {
    super("Avatar URL request is invalid", cause);
  }
}
