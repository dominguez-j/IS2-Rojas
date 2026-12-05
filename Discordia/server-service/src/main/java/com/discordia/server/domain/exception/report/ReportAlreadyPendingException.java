package com.discordia.server.domain.exception.report;

/**
 * Un miembro ya tiene un reporte pendiente sobre el mismo contenido. Se rechaza con 409 y un {@code
 * type} propio para que el cliente lo distinga de otros conflictos.
 */
public class ReportAlreadyPendingException extends RuntimeException {

  /** {@code type} del ProblemDetail (RFC 9457) con el que se responde. */
  public static final String PROBLEM_TYPE = "urn:discordia:problem:report-already-pending";

  public ReportAlreadyPendingException(String message) {
    super(message);
  }
}
