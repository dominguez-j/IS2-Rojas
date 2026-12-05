package com.discordia.server.domain.model;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class RolePermissionTest {

  private static final Long ROLE_ID = 7L;

  @Test
  void shouldGrantAPermissionActiveWithTheActor() {
    RolePermission permission = RolePermission.grant(ROLE_ID, Permission.VIEW_CHANNELS, " Mateo ");

    assertThat(permission.roleId()).isEqualTo(ROLE_ID);
    assertThat(permission.permission()).isEqualTo(Permission.VIEW_CHANNELS);
    assertThat(permission.createdBy()).isEqualTo("mateo");
    assertThat(permission.isActive()).isTrue();
    assertThat(permission.deletedAt()).isNull();
  }

  @Test
  void shouldRevokeKeepingTheOriginalGrant() {
    RolePermission granted = RolePermission.grant(ROLE_ID, Permission.VIEW_CHANNELS, "mateo");

    RolePermission revoked = granted.revoke("lucia");

    assertThat(revoked.isActive()).isFalse();
    assertThat(revoked.deletedBy()).isEqualTo("lucia");
    assertThat(revoked.createdAt()).isEqualTo(granted.createdAt());
    assertThat(revoked.createdBy()).isEqualTo(granted.createdBy());
  }

  @Test
  void shouldReviveClearingTheRevocation() {
    RolePermission granted = RolePermission.grant(ROLE_ID, Permission.VIEW_CHANNELS, "mateo");
    RolePermission revoked = granted.revoke("lucia");

    RolePermission revived = revoked.revive("lucia");

    assertThat(revived.isActive()).isTrue();
    assertThat(revived.deletedAt()).isNull();
    assertThat(revived.deletedBy()).isNull();
    assertThat(revived.createdAt()).isEqualTo(granted.createdAt());
    assertThat(revived.updatedBy()).isEqualTo("lucia");
  }
}
