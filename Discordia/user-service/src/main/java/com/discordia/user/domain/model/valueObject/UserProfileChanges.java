package com.discordia.user.domain.model.valueObject;

import com.discordia.user.domain.exception.EmptyProfileUpdateException;
import com.discordia.user.domain.exception.InvalidProfileStateSourceException;

/**
 * Cambios parciales de un perfil. {@code stateSource} solo acompaña a {@code state}; si se omite,
 * el cambio de estado es manual.
 */
public record UserProfileChanges(
    Alias alias,
    Description description,
    UserProfileState state,
    String statusText,
    UserProfileStateSource stateSource) {
  public UserProfileChanges {
    if (statusText != null) new ProfileStatusText(statusText);
    if (alias == null && description == null && state == null && statusText == null) {
      throw new EmptyProfileUpdateException();
    }
    if (stateSource != null && state == null) {
      throw new InvalidProfileStateSourceException("stateSource requires state");
    }
    if (stateSource == UserProfileStateSource.INACTIVITY
        && state != UserProfileState.IDLE
        && state != UserProfileState.ONLINE) {
      throw new InvalidProfileStateSourceException(
          "INACTIVITY only applies to IDLE or to returning to ONLINE");
    }
  }

  public UserProfileChanges(
      Alias alias, Description description, UserProfileState state, String statusText) {
    this(alias, description, state, statusText, null);
  }
}
