package com.discordia.bis.application.exception;

/** Signals that the caller must use a fresh key for a new upload attempt. */
public final class ExpiredMessageUploadReservation extends RuntimeException {
  public ExpiredMessageUploadReservation() {
    super("Message upload reservation has expired");
  }
}
