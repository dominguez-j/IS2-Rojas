package com.discordia.server.domain.exception.member;

/** El propietario no puede abandonar su servidor: antes debe transferirlo o eliminarlo. */
public class OwnerCannotLeaveServerException extends RuntimeException {
  public OwnerCannotLeaveServerException(String message) {
    super(message);
  }
}
