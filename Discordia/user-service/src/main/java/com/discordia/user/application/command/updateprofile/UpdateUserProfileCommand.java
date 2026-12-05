package com.discordia.user.application.command.updateprofile;

import com.discordia.user.domain.model.valueObject.AvatarCropChange;
import com.discordia.user.domain.model.valueObject.UserProfileState;
import com.discordia.user.domain.model.valueObject.UserProfileStateSource;
import com.discordia.user.domain.model.valueObject.Username;
import lombok.Builder;

@Builder
public record UpdateUserProfileCommand(
    String username,
    Username requesterUsername,
    String alias,
    String description,
    UserProfileState state,
    String statusText,
    AvatarCropChange avatarCrop,
    UserProfileStateSource stateSource) {
  public UpdateUserProfileCommand(
      String username,
      Username requesterUsername,
      String alias,
      String description,
      UserProfileState state,
      String statusText) {
    this(username, requesterUsername, alias, description, state, statusText, null, null);
  }
}
