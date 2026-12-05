package com.discordia.server.domain.exception.role;

/**
 * Intento de eliminar el rol que el servidor tiene configurado como rol por defecto. No es un rol
 * protegido para siempre: la vía soportada es dejar de configurarlo como tal y después eliminarlo,
 * así el servidor no queda con la referencia apuntando a un rol dado de baja.
 */
public class DefaultRoleDeletionException extends RuntimeException {

  /**
   * {@code type} del ProblemDetail (RFC 9457): el 409 lo comparte con el nombre repetido y el rol
   * ya asignado, así que el cliente necesita separarlos.
   */
  public static final String PROBLEM_TYPE = "urn:discordia:problem:default-role-deletion";

  public DefaultRoleDeletionException(String message) {
    super(message);
  }
}
