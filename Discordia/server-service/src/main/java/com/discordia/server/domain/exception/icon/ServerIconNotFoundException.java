package com.discordia.server.domain.exception.icon;

/** El servidor no tiene ícono, o la carga pedida no existe o no es de ese servidor. */
public class ServerIconNotFoundException extends RuntimeException {

  public ServerIconNotFoundException(String message) {
    super(message);
  }
}
