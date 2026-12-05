package com.discordia.server.domain.exception.member;

/**
 * Intento de moderar (expulsar/banear) a un miembro con un rol igual o superior en la jerarquía del
 * servidor. El propietario del servidor no está alcanzado por esta regla: siempre puede moderar a
 * cualquier miembro.
 */
public class MemberHierarchyViolationException extends RuntimeException {

  /**
   * {@code type} del ProblemDetail (RFC 9457) con el que se responde. El 403 no alcanza para
   * distinguir este rechazo de "no tenés permiso": el cliente traduce por status y mostraría el
   * mensaje equivocado. El URN identifica el problema sin prometer una URL resoluble.
   */
  public static final String PROBLEM_TYPE = "urn:discordia:problem:member-hierarchy-violation";

  public MemberHierarchyViolationException(String message) {
    super(message);
  }
}
