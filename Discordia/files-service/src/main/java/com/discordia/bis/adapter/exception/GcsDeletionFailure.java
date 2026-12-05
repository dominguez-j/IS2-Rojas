package com.discordia.bis.adapter.exception;

import com.google.cloud.storage.StorageException;
import java.util.Map;
import lombok.Getter;

/** Diagnóstico sanitizado de GCS; conserva la causa para inspección, nunca para imprimirla. */
@Getter
public final class GcsDeletionFailure extends RuntimeException {
  private final String operation;
  private final int statusCode;
  private final Map<String, Object> diagnostics;

  public GcsDeletionFailure(String operation, int statusCode) {
    super("GCS deletion operation failed");
    this.operation = operation;
    this.statusCode = statusCode;
    this.diagnostics = Map.of();
  }

  public GcsDeletionFailure(
      String operation, StorageException cause, Map<String, Object> diagnostics) {
    super("GCS deletion operation failed", cause);
    this.operation = operation;
    this.statusCode = cause.getCode();
    this.diagnostics = Map.copyOf(diagnostics);
  }
}
