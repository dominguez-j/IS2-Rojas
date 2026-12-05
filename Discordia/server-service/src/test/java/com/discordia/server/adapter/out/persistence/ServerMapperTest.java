package com.discordia.server.adapter.out.persistence;

import static org.assertj.core.api.Assertions.assertThat;

import com.discordia.server.adapter.out.persistence.server.ServerEntity;
import com.discordia.server.adapter.out.persistence.server.ServerMapper;
import com.discordia.server.domain.model.Server;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

@SpringBootTest
class ServerMapperTest {

  @Autowired private ServerMapper serverMapper;

  private static final UUID SERVER_ID = UUID.fromString("00000000-0000-0000-0000-000000000001");
  private static final String OWNER_USERNAME = "owner-username";

  @Test
  void shouldMapServerDomainToServerEntity() {
    Instant now = Instant.now();
    Server domain =
        new Server(
            SERVER_ID,
            "Dev Community",
            "Coding server",
            OWNER_USERNAME,
            null,
            now,
            OWNER_USERNAME,
            now,
            OWNER_USERNAME,
            null,
            null);

    ServerEntity entity = serverMapper.toEntity(domain);

    assertThat(entity).isNotNull();
    assertThat(entity.getServerId()).isEqualTo(SERVER_ID);
    assertThat(entity.getName()).isEqualTo("Dev Community");
    assertThat(entity.getDescription()).isEqualTo("Coding server");
    assertThat(entity.getOwnerUsername()).isEqualTo(OWNER_USERNAME);
    assertThat(entity.getCreatedAt()).isEqualTo(now);
    assertThat(entity.getUpdatedAt()).isEqualTo(now);
    assertThat(entity.getUpdatedBy()).isEqualTo(OWNER_USERNAME);
    assertThat(entity.getDeletedAt()).isNull();
    assertThat(entity.getDeletedBy()).isNull();
  }

  @Test
  void shouldMapServerEntityToServerDomain() {
    Instant now = Instant.now();
    ServerEntity entity =
        new ServerEntity(
            SERVER_ID,
            "Dev Community",
            "Coding server",
            OWNER_USERNAME,
            null,
            now,
            OWNER_USERNAME,
            now,
            OWNER_USERNAME,
            null,
            null);

    Server domain = serverMapper.toDomain(entity);

    assertThat(domain).isNotNull();
    assertThat(domain.serverId()).isEqualTo(SERVER_ID);
    assertThat(domain.name()).isEqualTo("Dev Community");
    assertThat(domain.description()).isEqualTo("Coding server");
    assertThat(domain.ownerUsername()).isEqualTo(OWNER_USERNAME);
    assertThat(domain.createdAt()).isEqualTo(now);
    assertThat(domain.updatedAt()).isEqualTo(now);
    assertThat(domain.updatedBy()).isEqualTo(OWNER_USERNAME);
    assertThat(domain.deletedAt()).isNull();
    assertThat(domain.deletedBy()).isNull();
  }
}
