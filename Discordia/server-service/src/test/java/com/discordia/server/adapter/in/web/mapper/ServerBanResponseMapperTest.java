package com.discordia.server.adapter.in.web.mapper;

import static org.assertj.core.api.Assertions.assertThat;

import com.discordia.server.adapter.in.web.dto.member.ServerBanResponse;
import com.discordia.server.domain.model.ServerBan;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

@SpringBootTest
class ServerBanResponseMapperTest {

  @Autowired private ServerBanResponseMapper mapper;

  private static final UUID SERVER_ID = UUID.fromString("00000000-0000-0000-0000-000000000001");
  private static final String USERNAME = "lucia";
  private static final String MODERATOR = "mateo";

  @Test
  void shouldMapDomainToResponse() {
    Instant bannedAt = Instant.parse("2026-10-06T12:00:00Z");
    ServerBan domain = ServerBan.of(SERVER_ID, USERNAME, MODERATOR, bannedAt, "Spam persistente");

    ServerBanResponse response = mapper.toResponse(domain);

    assertThat(response).isNotNull();
    assertThat(response.serverId()).isEqualTo(SERVER_ID);
    assertThat(response.username()).isEqualTo(USERNAME);
    assertThat(response.bannedBy()).isEqualTo(MODERATOR);
    assertThat(response.bannedAt()).isEqualTo(bannedAt);
    assertThat(response.reason()).isEqualTo("Spam persistente");
  }
}
