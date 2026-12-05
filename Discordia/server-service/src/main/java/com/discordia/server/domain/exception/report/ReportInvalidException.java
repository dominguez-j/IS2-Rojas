package com.discordia.server.domain.exception.report;

/**
 * Datos de un reporte que no cumplen las reglas del dominio. Extiende {@link
 * IllegalArgumentException} para que quien ya la atrapaba como tal siga haciéndolo.
 */
public class ReportInvalidException extends IllegalArgumentException {
  public ReportInvalidException(String message) {
    super(message);
  }
}
