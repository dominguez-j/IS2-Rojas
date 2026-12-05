package com.discordia.user.application.command.createprofile;

import com.discordia.user.domain.model.UserProfile;

public interface CreateUserProfileCommandHandler {
  UserProfile handle(CreateUserProfileCommand command);
}
