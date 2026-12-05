package com.discordia.server.application.port.in.channel;

import com.discordia.server.application.command.channel.GetChannelsByServerCommand;
import com.discordia.server.domain.model.Channel;
import java.util.List;

public interface GetChannelsByServerUseCase {
  List<Channel> execute(GetChannelsByServerCommand command);
}
