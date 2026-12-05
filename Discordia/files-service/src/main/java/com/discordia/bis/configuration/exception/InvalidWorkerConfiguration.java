package com.discordia.bis.configuration.exception;

/** Error de configuración con mensaje constante: no incluye valores del entorno. */
public final class InvalidWorkerConfiguration extends IllegalArgumentException {
  public InvalidWorkerConfiguration() {
    super("Worker configuration is invalid");
  }
}
