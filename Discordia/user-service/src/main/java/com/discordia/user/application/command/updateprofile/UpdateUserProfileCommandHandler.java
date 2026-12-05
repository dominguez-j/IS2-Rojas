package com.discordia.user.application.command.updateprofile;

import com.discordia.user.application.result.UserProfileDetails;

public interface UpdateUserProfileCommandHandler {
  UserProfileDetails handle(UpdateUserProfileCommand command);
}
