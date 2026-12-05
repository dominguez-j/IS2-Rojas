package com.discordia.server.domain.exception.server;

public class ServerNotFoundException extends RuntimeException {
  public ServerNotFoundException(String message) {
    super(message);
  }
}
