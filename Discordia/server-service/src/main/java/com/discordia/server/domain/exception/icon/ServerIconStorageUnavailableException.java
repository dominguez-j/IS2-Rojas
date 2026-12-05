package com.discordia.server.domain.exception.icon;

/** No se pudo firmar la carga o la lectura del ícono, o el almacenamiento no está configurado. */
public class ServerIconStorageUnavailableException extends RuntimeException {

  public ServerIconStorageUnavailableException(String message) {
    super(message);
  }

  public ServerIconStorageUnavailableException(String message, Throwable cause) {
    super(message, cause);
  }
}
