package com.discordia.user.configuration.transactionalWrappers.avatar;

import com.discordia.user.application.command.registeravatarupload.RegisterAvatarUploadCommand;
import com.discordia.user.application.command.registeravatarupload.RegisterAvatarUploadCommandHandler;
import com.discordia.user.configuration.transactionalWrappers.TransactionalCommandHandler;

public class TransactionalRegisterAvatarUploadCommandHandler
    extends TransactionalCommandHandler<RegisterAvatarUploadCommand>
    implements RegisterAvatarUploadCommandHandler {
  public TransactionalRegisterAvatarUploadCommandHandler(
      RegisterAvatarUploadCommandHandler delegate) {
    super(delegate::handle);
  }
}
