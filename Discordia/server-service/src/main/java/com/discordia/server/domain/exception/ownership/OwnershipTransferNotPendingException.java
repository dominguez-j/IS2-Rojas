package com.discordia.server.domain.exception.ownership;

public class OwnershipTransferNotPendingException extends RuntimeException {
  public OwnershipTransferNotPendingException(String message) {
    super(message);
  }
}
