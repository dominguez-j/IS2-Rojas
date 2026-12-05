package com.discordia.server.application.port.in.channel;

import com.discordia.server.application.command.channel.ListChannelMentionTargetsCommand;
import com.discordia.server.application.result.channel.ChannelMentionTargets;

public interface ListChannelMentionTargetsUseCase {
  ChannelMentionTargets execute(ListChannelMentionTargetsCommand command);
}
