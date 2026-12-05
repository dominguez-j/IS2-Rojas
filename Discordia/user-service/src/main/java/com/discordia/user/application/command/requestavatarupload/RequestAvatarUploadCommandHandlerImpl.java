package com.discordia.user.application.command.requestavatarupload;

import com.discordia.user.application.command.registeravatarupload.RegisterAvatarUploadCommand;
import com.discordia.user.application.command.registeravatarupload.RegisterAvatarUploadCommandHandler;
import com.discordia.user.application.port.out.SignedUrlProvider;
import com.discordia.user.application.port.out.UserRepositoryPort;
import com.discordia.user.application.result.SignedUploadUrl;
import com.discordia.user.domain.exception.ProfileNotFoundException;
import com.discordia.user.domain.exception.UserAccessDeniedException;
import com.discordia.user.domain.model.valueObject.AvatarContentType;
import com.discordia.user.domain.model.valueObject.Username;
import com.discordia.user.domain.port.out.UserProfileRepositoryPort;
import java.util.Objects;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public final class RequestAvatarUploadCommandHandlerImpl
    implements RequestAvatarUploadCommandHandler {
  private final UserRepositoryPort users;
  private final UserProfileRepositoryPort profiles;
  private final SignedUrlProvider signedUrls;
  private final RegisterAvatarUploadCommandHandler registerUpload;

  @Override
  public SignedUploadUrl handle(RequestAvatarUploadCommand command) {
    Objects.requireNonNull(command, "Command cannot be empty");
    Username username = new Username(command.username());
    if (!username.equals(command.requesterUsername())) {
      throw new UserAccessDeniedException("Only the profile owner can upload an avatar");
    }
    AvatarContentType contentType = new AvatarContentType(command.contentType());
    users
        .findByUsername(username)
        .filter(user -> user.deletedAt() == null)
        .orElseThrow(() -> new ProfileNotFoundException("Profile owner not found"));
    profiles
        .findProfileWithoutLogicalDeletionByOwnerUsername(username)
        .orElseThrow(() -> new ProfileNotFoundException("Profile not found"));
    SignedUploadUrl signed = signedUrls.createAvatarUploadUrl(username, contentType);
    // Signing is outside the DB transaction; commit the attempt before returning its URL.
    registerUpload.handle(
        new RegisterAvatarUploadCommand(username, contentType, signed, command.crop()));
    return signed;
  }
}
