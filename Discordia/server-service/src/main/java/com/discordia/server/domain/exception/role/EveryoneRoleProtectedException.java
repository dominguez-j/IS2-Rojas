package com.discordia.server.domain.exception.role;

/**
 * El rol @everyone es el rol por defecto que todo servidor necesita para existir: no se puede
 * eliminar ni modificar.
 */
public class EveryoneRoleProtectedException extends RuntimeException {
  public EveryoneRoleProtectedException(String message) {
    super(message);
  }
}
