package com.discordia.bis.application.exception;

/** La reserva de avatar ya no admite una nueva firma. */
public final class ExpiredAvatarReservation extends RuntimeException {
  public ExpiredAvatarReservation() {
    super("Avatar upload reservation has expired");
  }
}
