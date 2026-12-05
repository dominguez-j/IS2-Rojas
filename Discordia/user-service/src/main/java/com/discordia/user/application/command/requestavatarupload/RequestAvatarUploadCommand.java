package com.discordia.user.application.command.requestavatarupload;

import com.discordia.user.domain.model.valueObject.AvatarCrop;
import com.discordia.user.domain.model.valueObject.Username;

public record RequestAvatarUploadCommand(
    String username, Username requesterUsername, String contentType, AvatarCrop crop) {
  public RequestAvatarUploadCommand(
      String username, Username requesterUsername, String contentType) {
    this(username, requesterUsername, contentType, null);
  }
}
