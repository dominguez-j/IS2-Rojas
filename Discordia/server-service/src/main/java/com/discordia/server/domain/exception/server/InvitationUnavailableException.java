package com.discordia.server.domain.exception.server;

public class InvitationUnavailableException extends RuntimeException {
  public InvitationUnavailableException() {
    super("Invitation does not exist, expired, was revoked, or reached its usage limit");
  }
}
