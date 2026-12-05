package com.discordia.server.domain.exception.ownership;

public class OwnershipTransferNotFoundException extends RuntimeException {
  public OwnershipTransferNotFoundException(String message) {
    super(message);
  }
}
