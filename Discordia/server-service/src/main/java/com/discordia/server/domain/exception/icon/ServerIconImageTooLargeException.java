package com.discordia.server.domain.exception.icon;

/** El archivo supera el límite de tamaño del ícono de un servidor. */
public class ServerIconImageTooLargeException extends RuntimeException {

  public static final String PROBLEM_TYPE = "urn:discordia:problem:server-icon-image-too-large";

  public ServerIconImageTooLargeException(String message) {
    super(message);
  }
}
