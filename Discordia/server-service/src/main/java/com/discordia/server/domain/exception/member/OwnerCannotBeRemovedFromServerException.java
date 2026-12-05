package com.discordia.server.domain.exception.member;

/** El propietario del servidor no puede ser expulsado ni baneado: primero debe transferirlo. */
public class OwnerCannotBeRemovedFromServerException extends RuntimeException {
  public OwnerCannotBeRemovedFromServerException(String message) {
    super(message);
  }
}
