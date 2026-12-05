package com.discordia.server.adapter.out.persistence;

import static org.assertj.core.api.Assertions.assertThat;

import com.discordia.server.adapter.out.persistence.role.MemberRoleEntity;
import com.discordia.server.adapter.out.persistence.role.MemberRoleId;
import com.discordia.server.adapter.out.persistence.role.MemberRoleMapper;
import com.discordia.server.adapter.out.persistence.role.RoleEntity;
import com.discordia.server.adapter.out.persistence.role.RoleMapper;
import com.discordia.server.domain.model.MemberRole;
import com.discordia.server.domain.model.Role;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

@SpringBootTest
class RoleMapperTest {

  @Autowired private RoleMapper roleMapper;

  @Autowired private MemberRoleMapper memberRoleMapper;

  private static final UUID SERVER_ID = UUID.fromString("00000000-0000-0000-0000-000000000100");

  @Test
  void shouldMapRoleToEntityAndBack() {
    Instant now = Instant.now();
    Role role =
        new Role(7L, SERVER_ID, "Moderador", "#5B6EF5", 2, now, "mateo", now, "mateo", null, null);

    RoleEntity entity = roleMapper.toEntity(role);

    assertThat(entity.getRoleId()).isEqualTo(7L);
    assertThat(entity.getServerId()).isEqualTo(SERVER_ID);
    assertThat(entity.getName()).isEqualTo("Moderador");
    assertThat(entity.getColor()).isEqualTo("#5B6EF5");
    assertThat(entity.getPosition()).isEqualTo(2);

    Role back = roleMapper.toDomain(entity);
    assertThat(back).isEqualTo(role);
  }

  @Test
  void shouldMapMemberRoleToEntityAndBack() {
    Instant now = Instant.now();
    MemberRole assignment =
        new MemberRole(SERVER_ID, "lucia", 7L, now, "mateo", now, "mateo", null, null);

    MemberRoleEntity entity = memberRoleMapper.toEntity(assignment);

    assertThat(entity.getId()).isEqualTo(new MemberRoleId(SERVER_ID, "lucia", 7L));
    assertThat(entity.getCreatedBy()).isEqualTo("mateo");

    MemberRole back = memberRoleMapper.toDomain(entity);
    assertThat(back).isEqualTo(assignment);
  }
}
