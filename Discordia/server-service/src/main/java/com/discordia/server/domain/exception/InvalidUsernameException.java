package com.discordia.server.domain.exception;

/**
 * El username recibido no cumple las reglas de identidad de Discordia (vacío, con caracteres de
 * control o con una longitud fuera de rango).
 *
 * <p>Extiende {@link IllegalArgumentException} para no romper a los llamadores que hoy capturan esa
 * excepción genérica, como la validación del subject JWT en {@code UsernameSubjectValidator}.
 */
public class InvalidUsernameException extends IllegalArgumentException {
  public InvalidUsernameException(String message) {
    super(message);
  }
}
