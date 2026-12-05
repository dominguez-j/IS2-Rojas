package com.discordia.user.domain.policy.profile;

import com.discordia.user.domain.exception.*;

/** Normaliza y valida la descripción pública al construir el value object Description. */
public final class ProfileDescriptionPolicy {
  private ProfileDescriptionPolicy() {}

  /**
   * Convierte null en texto vacío, elimina espacios exteriores y comprueba que se pueda almacenar.
   *
   * @param providedDescription descripción recibida para el perfil, opcional
   * @return descripción normalizada con un máximo de 2000 caracteres
   * @throws InvalidTextInputException si contiene NUL
   * @throws TooLargeDescriptionException si supera 2000 caracteres después de normalizar
   */
  public static String normalizeAndValidateProfileDescription(String providedDescription) {
    String normalizedDescription = providedDescription == null ? "" : providedDescription.strip();
    if (normalizedDescription.indexOf('\0') >= 0)
      throw new InvalidTextInputException("Description");
    if (normalizedDescription.length() > 2000) throw new TooLargeDescriptionException();
    return normalizedDescription;
  }
}
