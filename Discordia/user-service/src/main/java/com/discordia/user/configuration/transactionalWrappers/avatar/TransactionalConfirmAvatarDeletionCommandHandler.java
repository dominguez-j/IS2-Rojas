package com.discordia.user.configuration.transactionalWrappers.avatar;

import com.discordia.user.application.command.confirmavatardeletion.*;
import com.discordia.user.configuration.transactionalWrappers.TransactionalCommandHandler;

public class TransactionalConfirmAvatarDeletionCommandHandler
    extends TransactionalCommandHandler<ConfirmAvatarDeletionCommand>
    implements ConfirmAvatarDeletionCommandHandler {
  public TransactionalConfirmAvatarDeletionCommandHandler(
      ConfirmAvatarDeletionCommandHandler delegate) {
    super(delegate::handle);
  }
}
