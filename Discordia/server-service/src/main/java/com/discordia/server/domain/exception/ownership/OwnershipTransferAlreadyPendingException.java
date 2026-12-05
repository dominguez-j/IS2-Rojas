package com.discordia.server.domain.exception.ownership;

public class OwnershipTransferAlreadyPendingException extends RuntimeException {
  public OwnershipTransferAlreadyPendingException(String message) {
    super(message);
  }
}
