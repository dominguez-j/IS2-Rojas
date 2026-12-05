package com.discordia.server.application.port.in.channel;

import com.discordia.server.application.command.channel.GetChannelAuthorizationCommand;
import com.discordia.server.application.result.channel.ChannelAuthorization;

public interface GetChannelAuthorizationUseCase {
  ChannelAuthorization execute(GetChannelAuthorizationCommand command);
}
