package com.discordia.server.domain.exception.server;

public class InvitationNotFoundException extends RuntimeException {
  public InvitationNotFoundException() {
    super("Invitation not found");
  }
}
