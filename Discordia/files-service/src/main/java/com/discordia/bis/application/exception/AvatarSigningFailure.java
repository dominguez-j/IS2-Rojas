package com.discordia.bis.application.exception;

/** No se pudo firmar una reserva o una descarga de avatar. */
public final class AvatarSigningFailure extends RuntimeException {
  public AvatarSigningFailure(Throwable cause) {
    super("Avatar URL could not be signed", cause);
  }
}
