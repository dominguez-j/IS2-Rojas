package com.discordia.user.adapter.in.web.service;

import com.discordia.user.adapter.in.web.dto.*;
import com.discordia.user.adapter.in.web.dto.AvatarUploadRequest;
import com.discordia.user.adapter.in.web.dto.AvatarUploadResponse;
import com.discordia.user.adapter.in.web.dto.ProfileMetadataResponse;
import com.discordia.user.adapter.in.web.dto.UpdateUserProfileRequest;
import com.discordia.user.adapter.in.web.dto.UserProfileResponse;
import com.discordia.user.adapter.in.web.mapper.AvatarCropWebMapper;
import com.discordia.user.application.command.deleteavatar.*;
import com.discordia.user.application.command.requestavatarupload.RequestAvatarUploadCommand;
import com.discordia.user.application.command.requestavatarupload.RequestAvatarUploadCommandHandler;
import com.discordia.user.application.command.updateavatarcolor.*;
import com.discordia.user.application.command.updateprofile.UpdateUserProfileCommand;
import com.discordia.user.application.command.updateprofile.UpdateUserProfileCommandHandler;
import com.discordia.user.application.query.getavatar.*;
import com.discordia.user.application.query.getavatarattempt.*;
import com.discordia.user.application.query.getavatarthumbnail.GetAvatarThumbnailQuery;
import com.discordia.user.application.query.getavatarthumbnail.GetAvatarThumbnailQueryHandler;
import com.discordia.user.application.query.getprofile.GetUserProfileQuery;
import com.discordia.user.application.query.getprofile.GetUserProfileQueryHandler;
import com.discordia.user.application.result.SignedUploadUrl;
import com.discordia.user.application.result.UserProfileDetails;
import com.discordia.user.domain.exception.UserAccessDeniedException;
import com.discordia.user.domain.model.valueObject.Username;
import java.security.Principal;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public final class UserProfileModelServiceImpl implements UserProfileModelService {
  private final GetUserProfileQueryHandler getProfile;
  private final UpdateUserProfileCommandHandler updateProfile;
  private final RequestAvatarUploadCommandHandler generateAvatarUpload;
  private final GetAvatarQueryHandler getAvatar;
  private final DeleteAvatarCommandHandler deleteAvatar;
  private final UpdateAvatarColorCommandHandler updateAvatarColor;
  private final GetAvatarAttemptQueryHandler getAvatarAttempt;
  private final GetAvatarThumbnailQueryHandler getAvatarThumbnail;
  private final AvatarCropWebMapper cropMapper;

  @Override
  public AvatarResponse getAvatar(String username, Principal principal) {
    var result = getAvatar.handle(new GetAvatarQuery(username, requesterUsername(principal)));
    return new AvatarResponse(
        result.uploadId(),
        result.url(),
        result.expiresAt(),
        result.fallbackColor(),
        cropMapper.toResponse(result.crop()));
  }

  @Override
  public AvatarThumbnailResponse getAvatarThumbnail(String username, Principal principal) {
    var result =
        getAvatarThumbnail.handle(
            new GetAvatarThumbnailQuery(username, requesterUsername(principal)));
    return new AvatarThumbnailResponse(
        result.uploadId(),
        result.url(),
        result.expiresAt(),
        result.width(),
        result.height(),
        cropMapper.toResponse(result.crop()),
        result.fallbackColor());
  }

  @Override
  public void deleteAvatar(String username, Principal principal) {
    deleteAvatar.handle(new DeleteAvatarCommand(username, requesterUsername(principal)));
  }

  @Override
  public void updateAvatarColor(String username, AvatarColorRequest request, Principal principal) {
    updateAvatarColor.handle(
        new UpdateAvatarColorCommand(
            username, requesterUsername(principal), request.fallbackColor()));
  }

  @Override
  public AvatarAttemptResponse getAvatarAttempt(
      String username, UUID uploadId, Principal principal) {
    var result =
        getAvatarAttempt.handle(
            new GetAvatarAttemptQuery(username, requesterUsername(principal), uploadId));
    return new AvatarAttemptResponse(
        result.uploadId(),
        result.status(),
        result.reason(),
        result.requestedAt(),
        result.expiresAt(),
        result.confirmationDeadline());
  }

  @Override
  public AvatarUploadResponse createAvatarUpload(
      String username, AvatarUploadRequest request, Principal principal) {
    SignedUploadUrl result =
        generateAvatarUpload.handle(
            new RequestAvatarUploadCommand(
                username,
                requesterUsername(principal),
                request.contentType(),
                cropMapper.toDomain(request.crop())));
    return new AvatarUploadResponse(
        result.uploadId(), "PUT", result.url(), result.expiresAt(), result.headers());
  }

  @Override
  public UserProfileResponse getByUsername(String username, Principal principal) {
    UserProfileDetails result =
        getProfile.handle(
            GetUserProfileQuery.builder()
                .username(username)
                .requesterUsername(requesterUsername(principal))
                .build());
    return toResponse(result);
  }

  @Override
  public UserProfileResponse update(
      String username, UpdateUserProfileRequest request, Principal principal) {
    UserProfileDetails result =
        updateProfile.handle(
            UpdateUserProfileCommand.builder()
                .username(username)
                .requesterUsername(requesterUsername(principal))
                .alias(request.alias())
                .description(request.description())
                .state(request.state())
                .statusText(request.statusText())
                .avatarCrop(cropMapper.toChange(request.avatarCrop()))
                .stateSource(request.stateSource())
                .build());
    return toResponse(result);
  }

  private UserProfileResponse toResponse(UserProfileDetails result) {
    return new UserProfileResponse(
        result.profileId(),
        result.username(),
        result.alias(),
        result.description(),
        result.state().name(),
        result.statusText(),
        new ProfileMetadataResponse(result.createdAt(), result.updatedAt(), result.deletedAt()),
        result.email(),
        result.stateSource() == null ? null : result.stateSource().name());
  }

  private Username requesterUsername(Principal principal) {
    if (principal == null) {
      throw new UserAccessDeniedException("User is not authenticated");
    }
    try {
      return new Username(principal.getName());
    } catch (RuntimeException exception) {
      throw new UserAccessDeniedException("Invalid requester username");
    }
  }
}
