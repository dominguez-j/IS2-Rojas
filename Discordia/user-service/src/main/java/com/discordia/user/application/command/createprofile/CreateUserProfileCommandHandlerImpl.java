package com.discordia.user.application.command.createprofile;

import com.discordia.user.domain.model.UserProfile;
import com.discordia.user.domain.model.valueObject.Username;
import com.discordia.user.domain.port.out.UserProfileRepositoryPort;
import java.util.Objects;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public final class CreateUserProfileCommandHandlerImpl implements CreateUserProfileCommandHandler {
  private final UserProfileRepositoryPort profileRepository;

  @Override
  public UserProfile handle(CreateUserProfileCommand command) {
    Objects.requireNonNull(command, "Command cannot be empty");
    Username username = new Username(command.username());
    UserProfile existing =
        profileRepository.findProfileWithoutLogicalDeletionByOwnerUsername(username).orElse(null);
    if (existing != null) {
      return existing;
    }
    UserProfile profile =
        UserProfile.createInitialProfileForAccount(
            UUID.randomUUID(), username, command.createdAt());
    return profileRepository.saveProfile(profile);
  }
}
