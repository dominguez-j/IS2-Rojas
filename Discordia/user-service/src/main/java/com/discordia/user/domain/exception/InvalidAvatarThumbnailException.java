package com.discordia.user.domain.exception;

/** Resultado de miniatura inválido, desconocido o contradictorio. */
public final class InvalidAvatarThumbnailException extends RuntimeException {
  public InvalidAvatarThumbnailException(String message) {
    super(message);
  }
}
