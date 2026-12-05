package com.discordia.voice.application.usecase;

import static org.assertj.core.api.Assertions.assertThat;

import com.discordia.voice.domain.model.VoiceRoom;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class VoiceRoomActivityServiceTest {

  private static final UUID SERVER = UUID.fromString("00000000-0000-0000-0000-000000000001");
  private static final UUID LOBBY = UUID.fromString("00000000-0000-0000-0000-000000000002");

  private final List<VoiceRoom.VoiceChannelRef> published = new ArrayList<>();
  private final VoiceRoomActivityService service =
      new VoiceRoomActivityService(
          (serverId, channelId) ->
              published.add(new VoiceRoom.VoiceChannelRef(serverId, channelId)));

  @Test
  void aVoiceChannelRoomNotifiesItsServerAndChannel() {
    service.participantsChanged(VoiceRoom.nameFor(SERVER, LOBBY));

    assertThat(published).containsExactly(new VoiceRoom.VoiceChannelRef(SERVER, LOBBY));
  }

  @Test
  void privateCallRoomsAndUnknownNamesAreIgnored() {
    service.participantsChanged(VoiceRoom.nameForCall(UUID.randomUUID()));
    service.participantsChanged("lobby");
    service.participantsChanged("not-a-uuid:" + LOBBY);
    service.participantsChanged(SERVER + ":" + LOBBY + ":extra");
    service.participantsChanged(null);

    assertThat(published).isEmpty();
  }
}
