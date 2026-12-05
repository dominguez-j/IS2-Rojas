package com.discordia.server.application.port.out;

import java.util.UUID;

public interface ChannelDeletionEventPort {
  void channelDeleted(UUID channelId, UUID serverId, String deletedBy);
}
