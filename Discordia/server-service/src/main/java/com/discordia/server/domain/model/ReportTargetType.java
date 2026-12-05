package com.discordia.server.domain.model;

import java.util.Arrays;

/**
 * Tipo de contenido reportado en un servidor. {@link #code()} es el valor que se persiste y el que
 * viaja por la API; el nombre de la constante es solo Java.
 */
public enum ReportTargetType {
  MESSAGE("message"),
  USER("user");

  private final String code;

  ReportTargetType(String code) {
    this.code = code;
  }

  public String code() {
    return code;
  }

  public static ReportTargetType fromCode(String code) {
    return Arrays.stream(values())
        .filter(type -> type.code.equals(code))
        .findFirst()
        .orElseThrow(
            () -> new IllegalArgumentException("Unknown report target type '" + code + "'"));
  }
}
