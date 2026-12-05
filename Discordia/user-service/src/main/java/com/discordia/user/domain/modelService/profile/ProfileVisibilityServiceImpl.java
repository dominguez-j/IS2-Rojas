package com.discordia.user.domain.modelService.profile;

import com.discordia.user.domain.model.UserProfile;
import com.discordia.user.domain.model.valueObject.Username;
import java.util.Optional;

/** Omite el email privado al construir una respuesta de perfil para otro solicitante. */
public final class ProfileVisibilityServiceImpl implements ProfileVisibilityService {
  @Override
  public Optional<String> findOwnerEmailVisibleToProfileRequester(
      UserProfile profileBeingRequested,
      Username requestingUsername,
      String emailFromProfileOwnerAccount) {
    return profileBeingRequested.username().equals(requestingUsername)
        ? Optional.ofNullable(emailFromProfileOwnerAccount)
        : Optional.empty();
  }
}
