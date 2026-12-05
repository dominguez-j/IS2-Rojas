package com.discordia.server.domain.exception.ownership;

public class OwnershipTransferTargetNotMemberException extends RuntimeException {
  public OwnershipTransferTargetNotMemberException(String message) {
    super(message);
  }
}
