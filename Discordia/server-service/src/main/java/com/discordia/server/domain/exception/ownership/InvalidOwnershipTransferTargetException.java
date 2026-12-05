package com.discordia.server.domain.exception.ownership;

public class InvalidOwnershipTransferTargetException extends RuntimeException {
  public InvalidOwnershipTransferTargetException(String message) {
    super(message);
  }
}
