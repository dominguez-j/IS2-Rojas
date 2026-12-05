package com.discordia.server.domain.exception.server;

public class ServerAccessDeniedException extends RuntimeException {
  public ServerAccessDeniedException(String message) {
    super(message);
  }
}
