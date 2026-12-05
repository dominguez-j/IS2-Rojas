package com.discordia.server.application.port.in.channel;

import com.discordia.server.application.command.channel.AssignChannelToCategoryCommand;
import com.discordia.server.domain.model.Channel;

public interface AssignChannelToCategoryUseCase {
  Channel execute(AssignChannelToCategoryCommand command, String requesterUsername);
}
