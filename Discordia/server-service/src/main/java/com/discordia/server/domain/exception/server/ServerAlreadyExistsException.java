package com.discordia.server.domain.exception.server;

public class ServerAlreadyExistsException extends RuntimeException {
  public ServerAlreadyExistsException(String message) {
    super(message);
  }
}
