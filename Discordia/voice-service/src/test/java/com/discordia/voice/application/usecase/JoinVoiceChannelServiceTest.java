package com.discordia.voice.application.usecase;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.discordia.voice.application.port.out.ServerDirectoryPort;
import com.discordia.voice.domain.exception.NotServerMemberException;
import com.discordia.voice.domain.exception.VoiceChannelNotFoundException;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class JoinVoiceChannelServiceTest {

  private static final UUID SERVER = UUID.randomUUID();
  private static final UUID LOBBY = UUID.randomUUID();

  private final ServerDirectoryPort servers =
      (serverId, accessToken) -> {
        if (!serverId.equals(SERVER)) {
          throw new NotServerMemberException("not a member");
        }
        return List.of(LOBBY);
      };

  private final JoinVoiceChannelService service =
      new JoinVoiceChannelService(servers, new FakeVoiceRooms(Map.of()));

  @Test
  void memberGetsAccessToTheChannelRoom() {
    var access = service.join(SERVER, LOBBY, "santi", "jwt");

    assertThat(access.url()).isEqualTo(FakeVoiceRooms.URL);
    assertThat(access.token()).isEqualTo("token:" + SERVER + ":" + LOBBY + ":santi");
  }

  @Test
  void rejectsChannelsThatAreNotVoiceChannelsOfTheServer() {
    assertThatThrownBy(() -> service.join(SERVER, UUID.randomUUID(), "santi", "jwt"))
        .isInstanceOf(VoiceChannelNotFoundException.class);
  }

  @Test
  void rejectsNonMembers() {
    assertThatThrownBy(() -> service.join(UUID.randomUUID(), LOBBY, "santi", "jwt"))
        .isInstanceOf(NotServerMemberException.class);
  }
}
