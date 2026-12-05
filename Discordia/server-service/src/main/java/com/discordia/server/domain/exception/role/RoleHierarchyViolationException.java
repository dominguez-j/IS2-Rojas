package com.discordia.server.domain.exception.role;

/**
 * Intento de administrar un rol que está por encima del propio en la jerarquía: renombrarlo,
 * recolorearlo, cambiarle los permisos, moverlo o borrarlo. El propietario no está alcanzado por
 * esta regla: está por encima de cualquier rol.
 */
public class RoleHierarchyViolationException extends RuntimeException {

  /** {@code type} del ProblemDetail (RFC 9457): mismo 403 que la falta de permiso, otro mensaje. */
  public static final String PROBLEM_TYPE = "urn:discordia:problem:role-hierarchy-violation";

  public RoleHierarchyViolationException(String message) {
    super(message);
  }
}
