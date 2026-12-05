package com.discordia.user.configuration.transactionalWrappers.avatar;

import com.discordia.user.application.command.retryavatardeletion.*;
import com.discordia.user.configuration.transactionalWrappers.TransactionalCommandHandler;

public class TransactionalRetryAvatarDeletionCommandHandler
    extends TransactionalCommandHandler<RetryAvatarDeletionCommand>
    implements RetryAvatarDeletionCommandHandler {
  public TransactionalRetryAvatarDeletionCommandHandler(
      RetryAvatarDeletionCommandHandler delegate) {
    super(delegate::handle);
  }
}
