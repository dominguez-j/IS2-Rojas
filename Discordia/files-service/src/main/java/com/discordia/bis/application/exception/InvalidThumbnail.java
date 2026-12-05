package com.discordia.bis.application.exception;

/** Invariante inválida del trabajo o la receta de miniatura. */
public final class InvalidThumbnail extends RuntimeException {
  public InvalidThumbnail() {
    super("Invalid thumbnail state or parameters");
  }
}
