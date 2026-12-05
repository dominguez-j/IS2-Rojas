package com.discordia.server.adapter.in.web.mapper;

import static org.assertj.core.api.Assertions.assertThat;

import com.discordia.server.adapter.in.web.dto.member.ServerMemberResponse;
import com.discordia.server.domain.model.ServerMember;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

@SpringBootTest
class ServerMemberResponseMapperTest {

  @Autowired private ServerMemberResponseMapper mapper;

  private static final UUID SERVER_ID = UUID.fromString("00000000-0000-0000-0000-000000000001");
  private static final String USERNAME = "username";

  @Test
  void shouldMapDomainToResponse() {
    Instant now = Instant.now();
    ServerMember domain = new ServerMember(SERVER_ID, USERNAME, now);

    ServerMemberResponse response = mapper.toResponse(domain, List.of("@everyone"));

    assertThat(response).isNotNull();
    assertThat(response.serverId()).isEqualTo(SERVER_ID);
    assertThat(response.username()).isEqualTo(USERNAME);
    assertThat(response.joinedAt()).isEqualTo(now);
    assertThat(response.roles()).containsExactly("@everyone");
  }
}
