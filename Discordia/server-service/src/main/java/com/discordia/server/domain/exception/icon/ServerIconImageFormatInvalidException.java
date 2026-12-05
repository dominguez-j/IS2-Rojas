package com.discordia.server.domain.exception.icon;

/** El archivo declarado no es PNG, JPEG ni WebP, o está vacío. */
public class ServerIconImageFormatInvalidException extends RuntimeException {

  public static final String PROBLEM_TYPE = "urn:discordia:problem:server-icon-image-format";

  public ServerIconImageFormatInvalidException(String message) {
    super(message);
  }
}
