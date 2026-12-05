package com.discordia.server.domain.exception.emoji;

/**
 * El archivo no es PNG, WebP ni GIF. Se decide por los bytes del archivo y no por el content type
 * declarado, que lo elige el cliente.
 */
public class EmojiImageFormatInvalidException extends RuntimeException {

  public static final String PROBLEM_TYPE = "urn:discordia:problem:emoji-image-format";

  public EmojiImageFormatInvalidException(String message) {
    super(message);
  }
}
