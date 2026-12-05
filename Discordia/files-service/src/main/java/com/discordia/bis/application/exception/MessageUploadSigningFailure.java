package com.discordia.bis.application.exception;

/** The upload grant could not be issued for a committed reservation. */
public final class MessageUploadSigningFailure extends RuntimeException {
  public MessageUploadSigningFailure(Throwable cause) {
    super("Message upload grant could not be issued", cause);
  }
}
