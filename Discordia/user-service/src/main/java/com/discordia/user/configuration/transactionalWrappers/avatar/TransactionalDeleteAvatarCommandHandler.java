package com.discordia.user.configuration.transactionalWrappers.avatar;

import com.discordia.user.application.command.deleteavatar.*;
import com.discordia.user.configuration.transactionalWrappers.TransactionalCommandHandler;

public class TransactionalDeleteAvatarCommandHandler
    extends TransactionalCommandHandler<DeleteAvatarCommand> implements DeleteAvatarCommandHandler {
  public TransactionalDeleteAvatarCommandHandler(DeleteAvatarCommandHandler delegate) {
    super(delegate::handle);
  }
}
