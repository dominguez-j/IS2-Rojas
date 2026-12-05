package com.discordia.user.configuration.transactionalWrappers.avatar;

import com.discordia.user.application.command.processavatarvalidation.ProcessAvatarValidationCommand;
import com.discordia.user.application.command.processavatarvalidation.ProcessAvatarValidationCommandHandler;
import com.discordia.user.configuration.transactionalWrappers.TransactionalCommandHandler;

public class TransactionalProcessAvatarValidationCommandHandler
    extends TransactionalCommandHandler<ProcessAvatarValidationCommand>
    implements ProcessAvatarValidationCommandHandler {
  public TransactionalProcessAvatarValidationCommandHandler(
      ProcessAvatarValidationCommandHandler delegate) {
    super(delegate::handle);
  }
}
