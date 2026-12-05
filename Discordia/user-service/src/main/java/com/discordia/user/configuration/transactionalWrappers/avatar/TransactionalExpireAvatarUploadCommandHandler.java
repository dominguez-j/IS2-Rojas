package com.discordia.user.configuration.transactionalWrappers.avatar;

import com.discordia.user.application.command.expireavatarupload.ExpireAvatarUploadCommand;
import com.discordia.user.application.command.expireavatarupload.ExpireAvatarUploadCommandHandler;
import com.discordia.user.configuration.transactionalWrappers.TransactionalCommandHandler;

public class TransactionalExpireAvatarUploadCommandHandler
    extends TransactionalCommandHandler<ExpireAvatarUploadCommand>
    implements ExpireAvatarUploadCommandHandler {
  public TransactionalExpireAvatarUploadCommandHandler(ExpireAvatarUploadCommandHandler delegate) {
    super(delegate::handle);
  }
}
