package com.discordia.user.domain.policy.profile;

import com.discordia.user.domain.exception.UserAccessDeniedException;
import com.discordia.user.domain.model.valueObject.Username;

/** Comprueba titularidad antes de editar los datos de un perfil. */
public final class ProfileOwnerPolicy {
  private ProfileOwnerPolicy() {}

  /**
   * Impide editar un perfil cuando el username autenticado no coincide con el propietario.
   *
   * @param profileOwnerUsername propietario obtenido de la cuenta consultada por el handler
   * @param requestingUsername solicitante autenticado; null también se rechaza
   * @throws UserAccessDeniedException si no coinciden ambas identidades
   */
  public static void requireRequesterToOwnProfile(
      Username profileOwnerUsername, Username requestingUsername) {
    if (!profileOwnerUsername.equals(requestingUsername))
      throw new UserAccessDeniedException("Only the profile owner can update it");
  }
}
