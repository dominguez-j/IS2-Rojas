package com.discordia.user.adapter.out.persistence.repository.profile;

import com.discordia.user.adapter.out.persistence.entity.profile.UserProfileEntity;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

/** Consultas JPA de user_profiles; el adaptador las traduce al puerto de dominio. */
public interface UserProfileRepository extends JpaRepository<UserProfileEntity, UUID> {
  /**
   * Busca por username sin distinguir mayúsculas y excluye perfiles con deleted_at definido. No
   * consulta el estado de la cuenta propietaria ni autoriza al solicitante.
   *
   * @param username identidad de la cuenta propietaria que se busca en user_profiles
   * @return fila de perfil sin baja lógica, o vacío si no existe una coincidencia
   */
  Optional<UserProfileEntity> findByUsernameIgnoreCaseAndDeletedAtIsNull(String username);
}
