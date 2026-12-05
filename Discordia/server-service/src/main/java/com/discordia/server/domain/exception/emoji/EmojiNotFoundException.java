package com.discordia.server.domain.exception.emoji;

public class EmojiNotFoundException extends RuntimeException {

  public EmojiNotFoundException(String message) {
    super(message);
  }
}
