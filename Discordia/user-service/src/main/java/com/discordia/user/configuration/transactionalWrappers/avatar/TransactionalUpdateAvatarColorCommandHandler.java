package com.discordia.user.configuration.transactionalWrappers.avatar;

import com.discordia.user.application.command.updateavatarcolor.*;
import com.discordia.user.configuration.transactionalWrappers.TransactionalCommandHandler;

public class TransactionalUpdateAvatarColorCommandHandler
    extends TransactionalCommandHandler<UpdateAvatarColorCommand>
    implements UpdateAvatarColorCommandHandler {
  public TransactionalUpdateAvatarColorCommandHandler(UpdateAvatarColorCommandHandler delegate) {
    super(delegate::handle);
  }
}
