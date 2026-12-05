package com.discordia.server.domain.exception.ownership;

public class OwnershipTransferAccessDeniedException extends RuntimeException {
  public OwnershipTransferAccessDeniedException(String message) {
    super(message);
  }
}
