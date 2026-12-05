package com.discordia.bis.application.exception;

/** Rechazo de identidad con un mensaje seguro para el límite HTTP. */
public final class InvalidServiceIdentity extends RuntimeException {
  public InvalidServiceIdentity() {
    super("Service identity is invalid");
  }
}
