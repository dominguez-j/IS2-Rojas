package com.discordia.voice.domain.exception;

public class NotServerMemberException extends RuntimeException {

  public NotServerMemberException(String message) {
    super(message);
  }
}
