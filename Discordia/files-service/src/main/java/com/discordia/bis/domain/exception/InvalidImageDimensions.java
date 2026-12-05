package com.discordia.bis.domain.exception;

/** Las dimensiones de una imagen deben ser positivas. */
public final class InvalidImageDimensions extends IllegalArgumentException {
  public InvalidImageDimensions() {
    super("Image dimensions must be positive");
  }
}
