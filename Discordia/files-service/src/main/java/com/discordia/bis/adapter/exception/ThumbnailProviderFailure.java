package com.discordia.bis.adapter.exception;

import java.util.Set;
import lombok.Getter;

/**
 * Error técnico con mensaje fijo; su causa se conserva sin imprimir URLs ni cuerpo del proveedor.
 */
@Getter
public final class ThumbnailProviderFailure extends RuntimeException {
  private final String diagnosticCode;
  private final int statusCode;

  public ThumbnailProviderFailure() {
    this("UNAVAILABLE", 0, null);
  }

  public ThumbnailProviderFailure(String diagnosticCode, int statusCode, Throwable cause) {
    super("Thumbnail provider operation failed", cause);
    this.diagnosticCode =
        Set.of("HTTP_STATUS", "READ_TIMEOUT", "INTERRUPTED", "IO_FAILURE")
                .contains(String.valueOf(diagnosticCode))
            ? diagnosticCode
            : "UNAVAILABLE";
    this.statusCode = statusCode >= 100 && statusCode <= 599 ? statusCode : 0;
  }
}
