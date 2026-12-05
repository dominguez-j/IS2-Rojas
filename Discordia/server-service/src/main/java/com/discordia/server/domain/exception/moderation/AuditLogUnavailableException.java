package com.discordia.server.domain.exception.moderation;

/** No se pudo consultar el registro de auditoría (Loki caído, lento o con error). */
public class AuditLogUnavailableException extends RuntimeException {

  public AuditLogUnavailableException(String message) {
    super(message);
  }

  public AuditLogUnavailableException(String message, Throwable cause) {
    super(message, cause);
  }
}
