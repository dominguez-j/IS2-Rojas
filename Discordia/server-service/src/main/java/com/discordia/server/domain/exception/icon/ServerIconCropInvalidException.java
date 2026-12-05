package com.discordia.server.domain.exception.icon;

/** El recorte del ícono no cumple los rangos o no entra en la imagen declarada. */
public class ServerIconCropInvalidException extends RuntimeException {

  public static final String PROBLEM_TYPE = "urn:discordia:problem:server-icon-crop";

  public ServerIconCropInvalidException(String message) {
    super(message);
  }
}
