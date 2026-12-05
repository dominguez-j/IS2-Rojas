package com.discordia.voice.application.usecase;

import com.discordia.voice.application.port.in.ListVoiceParticipantsUseCase;
import com.discordia.voice.application.port.out.ServerDirectoryPort;
import com.discordia.voice.application.port.out.VoiceRoomPort;
import com.discordia.voice.domain.model.VoiceParticipant;
import com.discordia.voice.domain.model.VoiceRoom;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.stereotype.Service;

@Service
public class ListVoiceParticipantsService implements ListVoiceParticipantsUseCase {

  private final ServerDirectoryPort servers;
  private final VoiceRoomPort rooms;

  public ListVoiceParticipantsService(ServerDirectoryPort servers, VoiceRoomPort rooms) {
    this.servers = servers;
    this.rooms = rooms;
  }

  @Override
  public Map<UUID, List<VoiceParticipant>> participants(UUID serverId, String accessToken) {
    List<UUID> channelIds = servers.voiceChannelIds(serverId, accessToken);
    Map<String, List<VoiceParticipant>> connected =
        rooms.participants(
            channelIds.stream().map(channelId -> VoiceRoom.nameFor(serverId, channelId)).toList());

    // Todos los canales de voz aparecen, aunque nadie esté conectado.
    Map<UUID, List<VoiceParticipant>> byChannel = new LinkedHashMap<>();
    for (UUID channelId : channelIds) {
      byChannel.put(
          channelId, connected.getOrDefault(VoiceRoom.nameFor(serverId, channelId), List.of()));
    }
    return byChannel;
  }
}
