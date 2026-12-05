package com.discordia.voice.application.usecase;

import com.discordia.voice.application.port.in.VoiceRoomActivityUseCase;
import com.discordia.voice.application.port.out.VoiceRoomEventsPort;
import com.discordia.voice.domain.model.VoiceRoom;
import org.springframework.stereotype.Service;

@Service
public class VoiceRoomActivityService implements VoiceRoomActivityUseCase {

  private final VoiceRoomEventsPort events;

  public VoiceRoomActivityService(VoiceRoomEventsPort events) {
    this.events = events;
  }

  @Override
  public void participantsChanged(String roomName) {
    // Las salas de llamadas privadas no se listan en ningún servidor: no hay a quién avisar.
    VoiceRoom.channelOf(roomName)
        .ifPresent(channel -> events.participantsChanged(channel.serverId(), channel.channelId()));
  }
}
