package com.discordia.voice.application.usecase;

import com.discordia.voice.application.port.in.JoinVoiceChannelUseCase;
import com.discordia.voice.application.port.out.ServerDirectoryPort;
import com.discordia.voice.application.port.out.VoiceRoomPort;
import com.discordia.voice.domain.exception.VoiceChannelNotFoundException;
import com.discordia.voice.domain.model.VoiceAccess;
import com.discordia.voice.domain.model.VoiceRoom;
import java.util.UUID;
import org.springframework.stereotype.Service;

@Service
public class JoinVoiceChannelService implements JoinVoiceChannelUseCase {

  private final ServerDirectoryPort servers;
  private final VoiceRoomPort rooms;

  public JoinVoiceChannelService(ServerDirectoryPort servers, VoiceRoomPort rooms) {
    this.servers = servers;
    this.rooms = rooms;
  }

  @Override
  public VoiceAccess join(UUID serverId, UUID channelId, String username, String accessToken) {
    if (!servers.voiceChannelIds(serverId, accessToken).contains(channelId)) {
      throw new VoiceChannelNotFoundException("Voice channel " + channelId + " not found");
    }
    return rooms.grantAccess(VoiceRoom.nameFor(serverId, channelId), username);
  }
}
