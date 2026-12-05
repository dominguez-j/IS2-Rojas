package com.discordia.user.application.command.registeravatarupload;

import com.discordia.user.application.result.SignedUploadUrl;
import com.discordia.user.domain.model.valueObject.AvatarContentType;
import com.discordia.user.domain.model.valueObject.AvatarCrop;
import com.discordia.user.domain.model.valueObject.Username;

public record RegisterAvatarUploadCommand(
    Username owner, AvatarContentType contentType, SignedUploadUrl signedUrl, AvatarCrop crop) {
  public RegisterAvatarUploadCommand(
      Username owner, AvatarContentType contentType, SignedUploadUrl signedUrl) {
    this(owner, contentType, signedUrl, null);
  }
}
