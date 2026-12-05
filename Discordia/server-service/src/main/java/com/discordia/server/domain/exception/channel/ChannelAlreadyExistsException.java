package com.discordia.server.domain.exception.channel;

public class ChannelAlreadyExistsException extends RuntimeException {
  public ChannelAlreadyExistsException(String message) {
    super(message);
  }
}
