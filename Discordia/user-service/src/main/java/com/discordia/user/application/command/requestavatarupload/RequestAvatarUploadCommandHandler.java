package com.discordia.user.application.command.requestavatarupload;

import com.discordia.user.application.result.SignedUploadUrl;

public interface RequestAvatarUploadCommandHandler {
  SignedUploadUrl handle(RequestAvatarUploadCommand command);
}
