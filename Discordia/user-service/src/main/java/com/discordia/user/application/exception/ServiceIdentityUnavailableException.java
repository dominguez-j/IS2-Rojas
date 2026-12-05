package com.discordia.user.application.exception;

/** No se pudo obtener un ID token de servicio para llamar a Files Service. */
public final class ServiceIdentityUnavailableException extends RuntimeException {
  public ServiceIdentityUnavailableException(Throwable cause) {
    super("Service identity is unavailable", cause);
  }

  public ServiceIdentityUnavailableException(String message) {
    super(message);
  }
}
