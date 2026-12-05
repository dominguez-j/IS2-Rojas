package com.discordia.user.adapter.out.persistence.mapper.profile;

import com.discordia.user.adapter.out.persistence.entity.profile.UserProfileEntity;
import com.discordia.user.domain.exception.*;
import com.discordia.user.domain.model.UserProfile;
import com.discordia.user.domain.model.valueObject.*;
import org.mapstruct.Mapper;
import org.mapstruct.MappingConstants;

/** Traduce perfiles entre el agregado de dominio y los campos JPA de user_profiles. */
@Mapper(componentModel = MappingConstants.ComponentModel.SPRING)
public interface UserProfileMapper {
  /**
   * Reconstruye el agregado al leer o guardar un perfil. Convierte username, alias, descripción y
   * metadata en value objects y ejecuta las invariantes del constructor de UserProfile. No consulta
   * ni modifica la base.
   *
   * @param persistedProfileEntity fila de perfil obtenida por el repositorio JPA; debe contener
   *     identidad, propietario, alias, descripción, estado y fecha de creación válidos
   * @return perfil con los mismos datos persistidos; un status_text null se representa como cadena
   *     vacía
   * @throws NullPointerException si faltan identidad, estado o entidad de persistencia
   * @throws InvalidTextInputException si username, alias, descripción o texto de estado contienen
   *     NUL
   * @throws InvalidAliasException si el alias normalizado no tiene entre 3 y 22 caracteres
   * @throws TooLargeDescriptionException si la descripción normalizada supera 2000 caracteres
   * @throws IllegalArgumentException si el texto de estado supera 64 caracteres
   */
  default UserProfile reconstructProfileFromPersistence(UserProfileEntity persistedProfileEntity) {
    return new UserProfile(
        persistedProfileEntity.getProfileId(),
        new Username(persistedProfileEntity.getUsername()),
        new Alias(persistedProfileEntity.getAlias()),
        new Description(persistedProfileEntity.getDescription()),
        persistedProfileEntity.getState(),
        persistedProfileEntity.getStateSource(),
        persistedProfileEntity.getStatusText(),
        new ProfileMetadata(
            new CreationDate(persistedProfileEntity.getCreatedAt()),
            persistedProfileEntity.getUpdatedAt(),
            persistedProfileEntity.getDeletedAt()));
  }

  /**
   * Copia los datos del agregado a una entidad JPA antes de guardarlo: identidad, propietario,
   * campos públicos y fechas de metadata. Extrae los valores de los value objects. No genera otro
   * ID, no altera el perfil y no ejecuta un guardado.
   *
   * @param userProfileToPersist agregado de dominio que el repositorio va a guardar
   * @return entidad JPA con los campos que representan ese perfil
   */
  default UserProfileEntity mapProfileToPersistenceEntity(UserProfile userProfileToPersist) {
    return UserProfileEntity.builder()
        .profileId(userProfileToPersist.profileId())
        .username(userProfileToPersist.username().value())
        .alias(userProfileToPersist.alias().value())
        .description(userProfileToPersist.description().value())
        .state(userProfileToPersist.state())
        .stateSource(userProfileToPersist.stateSource())
        .statusText(userProfileToPersist.statusText())
        .createdAt(userProfileToPersist.metadata().createdAt().value())
        .updatedAt(userProfileToPersist.metadata().updatedAt())
        .deletedAt(userProfileToPersist.metadata().deletedAt())
        .build();
  }
}
