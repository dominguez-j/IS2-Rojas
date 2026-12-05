package com.discordia.server.domain.exception.emoji;

/** El servidor no tiene lugares libres para otro emoji personalizado. */
public class EmojiCapacityExceededException extends RuntimeException {

  public static final String PROBLEM_TYPE = "urn:discordia:problem:emoji-capacity-exceeded";

  public EmojiCapacityExceededException(String message) {
    super(message);
  }
}
