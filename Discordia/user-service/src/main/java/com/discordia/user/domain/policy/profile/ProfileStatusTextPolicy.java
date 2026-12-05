package com.discordia.user.domain.policy.profile;

import com.discordia.user.domain.exception.InvalidTextInputException;

/** Valida el texto de estado antes de construir su value object o modificar un perfil. */
public final class ProfileStatusTextPolicy {
  private ProfileStatusTextPolicy() {}

  /**
   * Exige texto no null, como máximo 64 caracteres y sin NUL. No recorta ni normaliza el texto.
   *
   * @param profileStatusText texto de estado; una cadena vacía indica borrado explícito
   * @throws IllegalArgumentException si es null o supera 64 caracteres
   * @throws InvalidTextInputException si contiene NUL
   */
  public static void validateProfileStatusText(String profileStatusText) {
    if (profileStatusText == null || profileStatusText.length() > 64)
      throw new IllegalArgumentException("Profile status text must contain at most 64 characters");
    if (profileStatusText.indexOf('\0') >= 0)
      throw new InvalidTextInputException("Profile status text");
  }
}
