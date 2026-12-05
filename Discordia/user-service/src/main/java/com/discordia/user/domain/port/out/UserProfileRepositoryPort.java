package com.discordia.user.domain.port.out;

import com.discordia.user.domain.model.UserProfile;
import com.discordia.user.domain.model.valueObject.Username;
import java.util.Optional;

/**
 * Persistencia utilizada al crear, consultar y editar perfiles, sin tipos de JPA en el contrato.
 */
public interface UserProfileRepositoryPort {
  /**
   * Guarda los campos del agregado de perfil, tanto en su creación como después de una edición. La
   * transacción pertenece al flujo llamador: la creación participa del alta de cuenta y la edición
   * utiliza el wrapper transaccional de su command handler.
   *
   * @param userProfileToPersist perfil construido o modificado mediante sus operaciones de dominio
   * @return perfil reconstruido con los datos que devolvió persistencia
   */
  UserProfile saveProfile(UserProfile userProfileToPersist);

  /**
   * Busca el perfil de ese propietario excluyendo registros cuyo deleted_at de perfil no sea null.
   * Esta consulta no verifica la baja lógica ni la suspensión de la cuenta, ni los permisos del
   * solicitante; los handlers realizan esas comprobaciones según la operación.
   *
   * @param profileOwnerUsername identidad canónica de la cuenta propietaria del perfil
   * @return perfil sin baja lógica, o Optional.empty() si no existe o su propio deleted_at está
   *     definido
   */
  Optional<UserProfile> findProfileWithoutLogicalDeletionByOwnerUsername(
      Username profileOwnerUsername);
}
