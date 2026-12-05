package com.discordia.server.domain.exception.role;

/**
 * Intento de quitarle {@code administrator} al propio rol. Se rechaza para que un administrador no
 * pueda auto-privilegarse y dejar el servidor sin nadie capaz de administrarlo.
 */
public class AdministratorSelfRevocationException extends RuntimeException {

  /** {@code type} del ProblemDetail (RFC 9457) para que el cliente muestre su mensaje propio. */
  public static final String PROBLEM_TYPE = "urn:discordia:problem:administrator-self-revocation";

  public AdministratorSelfRevocationException(String message) {
    super(message);
  }
}
