package com.discordia.server.domain.exception.role;

/** El rol pertenece a otro servidor que el indicado en la ruta. */
public class RoleServerMismatchException extends RuntimeException {
  public RoleServerMismatchException(String message) {
    super(message);
  }
}
