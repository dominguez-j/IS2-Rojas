package com.discordia.user.domain.exception;

/**
 * La cuenta no tiene contraseña (ingresa con Google), así que no hay con qué confirmar que quien
 * configura el PIN es el dueño y no alguien con un access token robado.
 */
public class PinRequiresPasswordException extends RuntimeException {
  public PinRequiresPasswordException() {
    super("pin_requires_password");
  }
}
