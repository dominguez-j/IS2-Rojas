package com.discordia.server.domain.exception.channel;

public class ChannelRolePermissionNotFoundException extends RuntimeException {
  public ChannelRolePermissionNotFoundException(String message) {
    super(message);
  }
}
