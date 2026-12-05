package com.discordia.bis.application.exception;

import lombok.Getter;

/** Negativo concluyente del derivado; no consume nuevos intentos de la misma receta. */
@Getter
public final class ThumbnailRejected extends RuntimeException {
  private final String reason;

  public ThumbnailRejected(String reason) {
    super("Thumbnail output rejected");
    this.reason = reason;
  }
}
