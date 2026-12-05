package com.discordia.server.adapter.in.web.mapper;

import static org.assertj.core.api.Assertions.assertThat;

import com.discordia.server.adapter.in.web.dto.role.MemberRoleResponse;
import com.discordia.server.adapter.in.web.dto.role.RoleResponse;
import com.discordia.server.application.result.role.RoleWithPermissions;
import com.discordia.server.domain.model.MemberRole;
import com.discordia.server.domain.model.Permission;
import com.discordia.server.domain.model.Role;
import java.time.Instant;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

@SpringBootTest
class RoleResponseMapperTest {

  @Autowired private RoleResponseMapper mapper;

  private static final UUID SERVER_ID = UUID.fromString("00000000-0000-0000-0000-000000000100");

  @Test
  void shouldMapRoleToResponse() {
    Instant now = Instant.now();
    Role role =
        new Role(7L, SERVER_ID, "Moderador", "#5B6EF5", 2, now, "mateo", now, "mateo", null, null);

    RoleResponse response = mapper.toResponse(role);

    assertThat(response.roleId()).isEqualTo(7L);
    assertThat(response.serverId()).isEqualTo(SERVER_ID);
    assertThat(response.name()).isEqualTo("Moderador");
    assertThat(response.color()).isEqualTo("#5B6EF5");
    assertThat(response.position()).isEqualTo(2);
  }

  @Test
  void shouldMapThePermissionsOfARoleInCatalogOrder() {
    Instant now = Instant.now();
    Role role =
        new Role(7L, SERVER_ID, "Moderador", "#5B6EF5", 2, now, "mateo", now, "mateo", null, null);
    // Set con otro orden de iteración: la respuesta tiene que respetar el orden del catálogo.
    Set<Permission> permissions =
        new HashSet<>(Set.of(Permission.BAN_MEMBERS, Permission.VIEW_CHANNELS));

    RoleResponse response = mapper.toResponse(new RoleWithPermissions(role, permissions));

    assertThat(response.permissions()).containsExactly("view_channels", "ban_members");
  }

  @Test
  void shouldMapARoleWithoutPermissionsToAnEmptyList() {
    Instant now = Instant.now();
    Role role =
        new Role(7L, SERVER_ID, "Moderador", "#5B6EF5", 2, now, "mateo", now, "mateo", null, null);

    RoleResponse response = mapper.toResponse(new RoleWithPermissions(role, Set.of()));

    assertThat(response.permissions()).isEmpty();
  }

  @Test
  void shouldMapMemberRoleToResponse() {
    Instant now = Instant.now();
    MemberRole assignment =
        new MemberRole(SERVER_ID, "lucia", 7L, now, "mateo", now, "mateo", null, null);

    MemberRoleResponse response = mapper.toResponse(assignment);

    assertThat(response.serverId()).isEqualTo(SERVER_ID);
    assertThat(response.memberUsername()).isEqualTo("lucia");
    assertThat(response.roleId()).isEqualTo(7L);
  }
}
