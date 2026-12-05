package com.discordia.bis.domain.exception;

import java.util.Objects;
import lombok.Getter;

/** Negativo concluyente de contenido; no representa una falla técnica. */
@Getter
public final class ImageInspectionRejected extends RuntimeException {
  private final String reason;

  public ImageInspectionRejected(String reason) {
    super("Image content did not pass inspection");
    this.reason = Objects.requireNonNull(reason);
  }
}
