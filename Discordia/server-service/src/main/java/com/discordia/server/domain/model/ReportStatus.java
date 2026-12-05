package com.discordia.server.domain.model;

import java.util.Arrays;

/**
 * Estado de un reporte: pendiente de revisión o ya atendido (resuelto o descartado). {@link
 * #code()} es el valor que se persiste y el que viaja por la API.
 */
public enum ReportStatus {
  PENDING("pending"),
  RESOLVED("resolved"),
  DISMISSED("dismissed");

  private final String code;

  ReportStatus(String code) {
    this.code = code;
  }

  public String code() {
    return code;
  }

  public static ReportStatus fromCode(String code) {
    return Arrays.stream(values())
        .filter(status -> status.code.equals(code))
        .findFirst()
        .orElseThrow(() -> new IllegalArgumentException("Unknown report status '" + code + "'"));
  }
}
