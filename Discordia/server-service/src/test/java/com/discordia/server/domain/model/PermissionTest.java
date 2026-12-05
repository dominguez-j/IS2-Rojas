package com.discordia.server.domain.model;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.discordia.server.domain.exception.role.PermissionInvalidException;
import org.junit.jupiter.api.Test;

class PermissionTest {

  @Test
  void shouldExposeTheSameCodesThatTheApiAndTheClientUse() {
    assertThat(Permission.values())
        .extracting(Permission::code)
        .containsExactly(
            "view_channels",
            "send_messages",
            "connect",
            "add_reactions",
            "manage_messages",
            "manage_channels",
            "manage_categories",
            "manage_roles",
            "kick_members",
            "ban_members",
            "mute_members",
            "view_audit_log",
            "manage_reports",
            "manage_emojis",
            "mention_everyone",
            "administrator");
  }

  @Test
  void shouldResolveEveryCodeOfTheCatalog() {
    for (Permission permission : Permission.values()) {
      assertThat(Permission.fromCode(permission.code())).isEqualTo(permission);
    }
  }

  @Test
  void shouldRejectUnknownCode() {
    assertThatThrownBy(() -> Permission.fromCode("manage_everything"))
        .isInstanceOf(PermissionInvalidException.class)
        .hasMessageContaining("manage_everything");
  }

  @Test
  void shouldRejectNullCode() {
    assertThatThrownBy(() -> Permission.fromCode(null))
        .isInstanceOf(PermissionInvalidException.class);
  }
}
