package com.discordia.voice.application.usecase;

import com.discordia.voice.application.port.out.VoiceRoomPort;
import com.discordia.voice.domain.model.VoiceAccess;
import com.discordia.voice.domain.model.VoiceParticipant;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

class FakeVoiceRooms implements VoiceRoomPort {

  static final String URL = "wss://discordia.livekit.cloud";

  private final Map<String, List<VoiceParticipant>> connected;
  List<String> requestedRooms = List.of();

  FakeVoiceRooms(Map<String, List<VoiceParticipant>> connected) {
    this.connected = connected;
  }

  @Override
  public VoiceAccess grantAccess(String roomName, String username) {
    return new VoiceAccess(URL, "token:" + roomName + ":" + username);
  }

  @Override
  public Map<String, List<VoiceParticipant>> participants(List<String> roomNames) {
    requestedRooms = roomNames;
    return connected.entrySet().stream()
        .filter(entry -> roomNames.contains(entry.getKey()))
        .collect(Collectors.toMap(Map.Entry::getKey, Map.Entry::getValue));
  }
}
