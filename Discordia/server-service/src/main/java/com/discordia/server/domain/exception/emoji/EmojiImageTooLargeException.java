package com.discordia.server.domain.exception.emoji;

/** El archivo supera el límite de tamaño de un emoji. */
public class EmojiImageTooLargeException extends RuntimeException {

  public static final String PROBLEM_TYPE = "urn:discordia:problem:emoji-image-too-large";

  public EmojiImageTooLargeException(String message) {
    super(message);
  }
}
