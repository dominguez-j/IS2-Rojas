package com.discordia.server.adapter.out.persistence;

import static org.assertj.core.api.Assertions.assertThat;

import com.discordia.server.adapter.out.persistence.member.ServerMemberEntity;
import com.discordia.server.adapter.out.persistence.member.ServerMemberId;
import com.discordia.server.adapter.out.persistence.member.ServerMemberMapper;
import com.discordia.server.domain.model.ServerMember;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

@SpringBootTest
class ServerMemberMapperTest {

  @Autowired private ServerMemberMapper mapper;

  private static final UUID SERVER_ID = UUID.fromString("00000000-0000-0000-0000-000000000001");
  private static final String USERNAME = "username";

  @Test
  void shouldMapEntityToDomain() {
    Instant now = Instant.now();
    ServerMemberEntity entity =
        new ServerMemberEntity(new ServerMemberId(SERVER_ID, USERNAME), now);

    ServerMember domain = mapper.toDomain(entity);

    assertThat(domain).isNotNull();
    assertThat(domain.serverId()).isEqualTo(SERVER_ID);
    assertThat(domain.username()).isEqualTo(USERNAME);
    assertThat(domain.joinedAt()).isEqualTo(now);
  }

  @Test
  void shouldMapDomainToEntity() {
    Instant now = Instant.now();
    ServerMember domain = new ServerMember(SERVER_ID, USERNAME, now);

    ServerMemberEntity entity = mapper.toEntity(domain);

    assertThat(entity).isNotNull();
    assertThat(entity.getId()).isNotNull();
    assertThat(entity.getId().getServerId()).isEqualTo(SERVER_ID);
    assertThat(entity.getId().getUsername()).isEqualTo(USERNAME);
    assertThat(entity.getJoinedAt()).isEqualTo(now);
  }
}
