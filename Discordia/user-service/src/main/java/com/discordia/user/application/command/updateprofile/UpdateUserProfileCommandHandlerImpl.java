package com.discordia.user.application.command.updateprofile;

import com.discordia.user.application.port.out.PresenceStateNotifier;
import com.discordia.user.application.port.out.UserRepositoryPort;
import com.discordia.user.application.query.getprofile.GetUserProfileMapper;
import com.discordia.user.application.result.UserProfileDetails;
import com.discordia.user.domain.exception.AvatarCropTargetChangedException;
import com.discordia.user.domain.exception.ProfileNotFoundException;
import com.discordia.user.domain.model.User;
import com.discordia.user.domain.model.UserProfile;
import com.discordia.user.domain.model.valueObject.AvatarCropChange;
import com.discordia.user.domain.model.valueObject.Username;
import com.discordia.user.domain.policy.profile.ProfileOwnerPolicy;
import com.discordia.user.domain.port.out.AvatarUploadRepositoryPort;
import com.discordia.user.domain.port.out.UserProfileRepositoryPort;
import java.time.Clock;
import java.util.Objects;
import lombok.RequiredArgsConstructor;

@RequiredArgsConstructor
public final class UpdateUserProfileCommandHandlerImpl implements UpdateUserProfileCommandHandler {
  private final UserProfileRepositoryPort profileRepository;
  private final UserRepositoryPort userRepository;
  private final UpdateUserProfileMapper updateMapper;
  private final GetUserProfileMapper detailsMapper;
  private final Clock clock;
  private final AvatarUploadRepositoryPort uploads;
  private final PresenceStateNotifier presenceNotifier;

  @Override
  public UserProfileDetails handle(UpdateUserProfileCommand command) {
    Objects.requireNonNull(command, "Command cannot be empty");
    Username username = new Username(command.username());
    User owner =
        userRepository
            .findByUsername(username)
            .filter(user -> user.deletedAt() == null)
            .orElseThrow(() -> new ProfileNotFoundException("Profile owner not found"));
    ProfileOwnerPolicy.requireRequesterToOwnProfile(owner.username(), command.requesterUsername());

    if (!uploads.lockOwner(username)) throw new ProfileNotFoundException("Profile owner not found");
    UserProfile profile =
        profileRepository
            .findProfileWithoutLogicalDeletionByOwnerUsername(username)
            .orElseThrow(() -> new ProfileNotFoundException("Profile not found"));
    if (command.avatarCrop() != null) applyCrop(username, command.avatarCrop());
    var changedAt = clock.instant().truncatedTo(java.time.temporal.ChronoUnit.MICROS);
    var previousState = profile.state();
    if (command.alias() != null
        || command.description() != null
        || command.state() != null
        || command.statusText() != null
        || command.avatarCrop() == null) {
      profile.update(updateMapper.toChanges(command), changedAt);
    } else {
      profile.recordAvatarCropChange(changedAt);
    }
    UserProfile saved = profileRepository.saveProfile(profile);
    if (saved.state() != previousState) {
      presenceNotifier.notifyAfterCommit(username, saved.state());
    }
    return detailsMapper.toDetails(saved, owner.email());
  }

  private void applyCrop(Username owner, AvatarCropChange change) {
    var current =
        uploads
            .findCurrent(owner)
            .filter(upload -> upload.uploadId().equals(change.uploadId()))
            .orElseThrow(AvatarCropTargetChangedException::new);
    uploads.save(current.withCrop(change.crop()));
  }
}
