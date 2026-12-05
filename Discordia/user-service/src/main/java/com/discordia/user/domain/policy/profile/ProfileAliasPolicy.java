package com.discordia.user.domain.policy.profile;

import com.discordia.user.domain.exception.*;

/** Normaliza y valida el alias público al construir el value object Alias. */
public final class ProfileAliasPolicy {
  private ProfileAliasPolicy() {}

  /**
   * Rechaza NUL, elimina espacios exteriores y exige entre 3 y 22 caracteres.
   *
   * @param providedAlias texto recibido para el alias del perfil
   * @return alias normalizado para construir el value object
   * @throws EmptyAliasException si el texto es null, vacío o sólo contiene espacios
   * @throws InvalidTextInputException si contiene NUL
   * @throws InvalidAliasException si el alias normalizado queda fuera del rango permitido
   */
  public static String normalizeAndValidateProfileAlias(String providedAlias) {
    if (providedAlias == null || providedAlias.isBlank()) throw new EmptyAliasException();
    if (providedAlias.indexOf('\0') >= 0) throw new InvalidTextInputException("Alias");
    String normalizedAlias = providedAlias.strip();
    if (normalizedAlias.length() < 3 || normalizedAlias.length() > 22)
      throw new InvalidAliasException(normalizedAlias);
    return normalizedAlias;
  }
}
