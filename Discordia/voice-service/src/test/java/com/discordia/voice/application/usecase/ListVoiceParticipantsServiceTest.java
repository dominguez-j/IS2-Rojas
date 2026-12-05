package com.discordia.voice.application.usecase;

import static org.assertj.core.api.Assertions.assertThat;

import com.discordia.voice.domain.model.VoiceParticipant;
import com.discordia.voice.domain.model.VoiceRoom;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class ListVoiceParticipantsServiceTest {

  private static final UUID SERVER = UUID.randomUUID();
  private static final UUID LOBBY = UUID.randomUUID();
  private static final UUID GAMING = UUID.randomUUID();

  @Test
  void listsEveryVoiceChannelEvenWhenEmpty() {
    var ana = new VoiceParticipant("ana", false, false, false, false);
    var rooms = new FakeVoiceRooms(Map.of(VoiceRoom.nameFor(SERVER, LOBBY), List.of(ana)));
    var service =
        new ListVoiceParticipantsService((serverId, token) -> List.of(LOBBY, GAMING), rooms);

    var byChannel = service.participants(SERVER, "jwt");

    assertThat(byChannel)
        .containsExactly(Map.entry(LOBBY, List.of(ana)), Map.entry(GAMING, List.of()));
    assertThat(rooms.requestedRooms)
        .containsExactly(VoiceRoom.nameFor(SERVER, LOBBY), VoiceRoom.nameFor(SERVER, GAMING));
  }
}
