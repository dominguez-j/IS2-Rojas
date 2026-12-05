package com.discordia.user.domain.model.valueObject;

import com.discordia.user.domain.policy.profile.ProfileStatusTextPolicy;

/** Texto de estado inmutable del perfil; una cadena vacía permite borrarlo explícitamente. */
public record ProfileStatusText(String value) {
  public ProfileStatusText {
    ProfileStatusTextPolicy.validateProfileStatusText(value);
  }
}
