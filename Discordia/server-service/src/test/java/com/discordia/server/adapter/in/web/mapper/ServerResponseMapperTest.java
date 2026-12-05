package com.discordia.server.adapter.in.web.mapper;

import static org.assertj.core.api.Assertions.assertThat;

import com.discordia.server.adapter.in.web.dto.server.ServerDetailResponse;
import com.discordia.server.adapter.in.web.dto.server.ServerResponse;
import com.discordia.server.application.result.server.ServerWithPermissions;
import com.discordia.server.domain.model.EffectivePermissions;
import com.discordia.server.domain.model.Permission;
import com.discordia.server.domain.model.Server;
import java.time.Instant;
import java.util.EnumSet;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

@SpringBootTest
class ServerResponseMapperTest {

  @Autowired private ServerResponseMapper mapper;

  private static final UUID SERVER_ID = UUID.fromString("00000000-0000-0000-0000-000000000001");
  private static final String OWNER_USERNAME = "owner-username";

  @Test
  void shouldMapServerDomainToResponse() {
    Instant now = Instant.now();
    Server domain =
        new Server(
            SERVER_ID,
            "Dev Community",
            "Coding server",
            OWNER_USERNAME,
            7L,
            now,
            OWNER_USERNAME,
            now,
            OWNER_USERNAME,
            null,
            null);

    ServerResponse response = mapper.toResponse(domain);

    assertThat(response).isNotNull();
    assertThat(response.serverId()).isEqualTo(SERVER_ID);
    assertThat(response.name()).isEqualTo("Dev Community");
    assertThat(response.description()).isEqualTo("Coding server");
    assertThat(response.ownerUsername()).isEqualTo(OWNER_USERNAME);
    assertThat(response.defaultRoleId()).isEqualTo(7L);
    assertThat(response.createdAt()).isEqualTo(now);
    assertThat(response.updatedAt()).isEqualTo(now);
  }

  @Test
  void shouldMapServerWithPermissionsToDetailResponse() {
    Instant now = Instant.now();
    Server domain =
        new Server(
            SERVER_ID,
            "Dev Community",
            "Coding server",
            OWNER_USERNAME,
            7L,
            now,
            OWNER_USERNAME,
            now,
            OWNER_USERNAME,
            null,
            null);
    ServerWithPermissions result =
        new ServerWithPermissions(
            domain,
            EffectivePermissions.of(
                EnumSet.of(Permission.VIEW_CHANNELS, Permission.MANAGE_CHANNELS)));

    ServerDetailResponse response =
        mapper.toDetailResponse(domain, result.viewerPermissions().granted());

    assertThat(response.serverId()).isEqualTo(SERVER_ID);
    assertThat(response.name()).isEqualTo("Dev Community");
    // Los códigos viajan ordenados como en RoleResponse, no en orden de catálogo.
    assertThat(response.myPermissions()).containsExactly("manage_channels", "view_channels");
  }
}
