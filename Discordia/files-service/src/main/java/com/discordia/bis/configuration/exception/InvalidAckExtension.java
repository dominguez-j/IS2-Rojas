package com.discordia.bis.configuration.exception;

public final class InvalidAckExtension extends IllegalArgumentException {
  public InvalidAckExtension() {
    super("ACK extension period must be at least sixty seconds");
  }
}
