package com.discordia.server.application.port.in.channel;

import com.discordia.server.application.command.channel.UpdateChannelCommand;
import com.discordia.server.domain.model.Channel;

public interface UpdateChannelUseCase {
  Channel execute(UpdateChannelCommand command, String requesterUsername);
}
