package com.discordia.bis.application.exception;

/** La misma clave de idempotencia se reutilizó con otro propietario o tipo de contenido. */
public final class AvatarReservationConflict extends RuntimeException {
  public AvatarReservationConflict() {
    super("Avatar reservation identity conflicts with durable state");
  }
}
