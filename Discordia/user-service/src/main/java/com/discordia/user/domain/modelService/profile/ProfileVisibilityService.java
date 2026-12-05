package com.discordia.user.domain.modelService.profile;

import com.discordia.user.domain.model.UserProfile;
import com.discordia.user.domain.model.valueObject.Username;
import java.util.Optional;

/**
 * Decide si la respuesta de consulta de perfil puede incluir el email privado del propietario. No
 * consulta la cuenta ni autoriza el acceso al perfil: el handler realiza esas comprobaciones antes
 * de construir la respuesta.
 */
public interface ProfileVisibilityService {
  /**
   * Devuelve el email de la cuenta únicamente si el solicitante es propietario del perfil. Una
   * consulta de otro usuario sigue pudiendo devolver los campos públicos, pero omite el email.
   *
   * @param profileBeingRequested perfil que el handler obtuvo de persistencia
   * @param requestingUsername username del solicitante autenticado; null produce un resultado vacío
   * @param emailFromProfileOwnerAccount email que el handler obtuvo de la cuenta propietaria, nunca
   *     de una copia almacenada en el perfil; si es null, devuelve un resultado vacío
   * @return email de la cuenta si coinciden ambos usernames y existe email; Optional.empty() si el
   *     solicitante es otro usuario, no se indicó solicitante o no existe email
   */
  Optional<String> findOwnerEmailVisibleToProfileRequester(
      UserProfile profileBeingRequested,
      Username requestingUsername,
      String emailFromProfileOwnerAccount);
}
