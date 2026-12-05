package com.discordia.server.application.port.in.channel;

import com.discordia.server.application.command.channel.CreateChannelCommand;
import com.discordia.server.domain.model.Channel;

public interface CreateChannelUseCase {
  Channel execute(CreateChannelCommand command, String requesterUsername);
}
