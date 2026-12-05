package com.discordia.user.domain.exception;

/** El recorte declarado no representa un círculo contenido en la imagen declarada. */
public final class InvalidAvatarCropException extends RuntimeException {
  public InvalidAvatarCropException(String message) {
    super(message);
  }
}
