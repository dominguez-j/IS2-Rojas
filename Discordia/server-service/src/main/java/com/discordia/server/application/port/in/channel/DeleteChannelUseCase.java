package com.discordia.server.application.port.in.channel;

import com.discordia.server.application.command.channel.DeleteChannelCommand;

public interface DeleteChannelUseCase {
  void execute(DeleteChannelCommand command);
}
