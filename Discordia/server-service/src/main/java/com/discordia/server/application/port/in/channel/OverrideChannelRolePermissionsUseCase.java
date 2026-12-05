package com.discordia.server.application.port.in.channel;

import com.discordia.server.application.command.channel.OverrideChannelRolePermissionsCommand;
import com.discordia.server.application.result.channel.ChannelRolePermissionsOverride;

public interface OverrideChannelRolePermissionsUseCase {
  ChannelRolePermissionsOverride execute(
      OverrideChannelRolePermissionsCommand command, String requesterUsername);
}
