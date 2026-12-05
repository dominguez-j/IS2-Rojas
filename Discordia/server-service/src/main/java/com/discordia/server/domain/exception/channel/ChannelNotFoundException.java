package com.discordia.server.domain.exception.channel;

public class ChannelNotFoundException extends RuntimeException {
  public ChannelNotFoundException(String message) {
    super(message);
  }
}
