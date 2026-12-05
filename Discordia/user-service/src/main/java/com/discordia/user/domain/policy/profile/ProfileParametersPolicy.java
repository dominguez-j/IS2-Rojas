package com.discordia.user.domain.policy.profile;

import com.discordia.user.domain.model.valueObject.*;
import java.util.Objects;
import java.util.UUID;

/** Exige los campos obligatorios al construir el agregado de perfil. */
public final class ProfileParametersPolicy {
  private ProfileParametersPolicy() {}

  /**
   * Comprueba presencia de los campos obligatorios antes de construir UserProfile. Los value
   * objects recibidos ya validaron sus propios formatos durante su construcción.
   *
   * @param profileId identidad del perfil
   * @param profileOwnerUsername identidad de la cuenta propietaria
   * @param alias alias público validado
   * @param description descripción validada, que puede representar texto vacío
   * @param profileState estado visible del perfil
   * @param profileMetadata metadata con fecha de creación
   * @throws NullPointerException si falta alguno de estos campos
   */
  public static void validateRequiredProfileFields(
      UUID profileId,
      Username profileOwnerUsername,
      Alias alias,
      Description description,
      UserProfileState profileState,
      ProfileMetadata profileMetadata) {
    Objects.requireNonNull(profileId, "Profile ID cannot be empty");
    Objects.requireNonNull(profileOwnerUsername, "Username cannot be empty");
    Objects.requireNonNull(alias, "Alias cannot be empty");
    Objects.requireNonNull(description, "Description cannot be empty");
    Objects.requireNonNull(profileState, "Profile state cannot be empty");
    Objects.requireNonNull(profileMetadata, "Profile metadata cannot be empty");
  }
}
