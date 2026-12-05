package com.discordia.server.application.port.in.channel;

import com.discordia.server.application.command.channel.ListVisibleChannelsCommand;
import com.discordia.server.application.result.channel.VisibleChannel;
import java.util.List;

public interface ListVisibleChannelsUseCase {
  List<VisibleChannel> execute(ListVisibleChannelsCommand command);
}
