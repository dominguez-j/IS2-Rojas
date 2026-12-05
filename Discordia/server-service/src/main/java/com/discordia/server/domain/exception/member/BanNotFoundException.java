package com.discordia.server.domain.exception.member;

public class BanNotFoundException extends RuntimeException {
  public BanNotFoundException(String message) {
    super(message);
  }
}
