package com.discordia.user.adapter.in.web.service;

import com.discordia.user.adapter.in.web.dto.*;
import com.discordia.user.adapter.in.web.dto.AvatarUploadRequest;
import com.discordia.user.adapter.in.web.dto.AvatarUploadResponse;
import com.discordia.user.adapter.in.web.dto.UpdateUserProfileRequest;
import com.discordia.user.adapter.in.web.dto.UserProfileResponse;
import java.security.Principal;
import java.util.UUID;

public interface UserProfileModelService {
  AvatarResponse getAvatar(String username, Principal principal);

  AvatarThumbnailResponse getAvatarThumbnail(String username, Principal principal);

  void deleteAvatar(String username, Principal principal);

  void updateAvatarColor(String username, AvatarColorRequest request, Principal principal);

  AvatarAttemptResponse getAvatarAttempt(String username, UUID uploadId, Principal principal);

  AvatarUploadResponse createAvatarUpload(
      String username, AvatarUploadRequest request, Principal principal);

  UserProfileResponse getByUsername(String username, Principal principal);

  UserProfileResponse update(
      String username, UpdateUserProfileRequest request, Principal principal);
}
