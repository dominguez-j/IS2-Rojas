package com.discordia.user.application.exception;

/** Files Service rechazó o no pudo completar una solicitud firmada. */
public final class FilesServiceIntegrationException extends RuntimeException {
  private final int status;
  private final String code;

  public FilesServiceIntegrationException(int status, String code) {
    super("Files Service request failed");
    this.status = status;
    this.code = code;
  }

  public FilesServiceIntegrationException(int status, String code, Throwable cause) {
    super("Files Service request failed", cause);
    this.status = status;
    this.code = code;
  }

  public int status() {
    return status;
  }

  public String code() {
    return code;
  }
}
