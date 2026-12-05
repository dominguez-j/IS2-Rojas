package com.discordia.server.domain.model;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.discordia.server.domain.exception.role.RoleColorInvalidException;
import com.discordia.server.domain.exception.role.RoleNameInvalidException;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class RoleTest {

  private static final UUID SERVER_ID = UUID.fromString("00000000-0000-0000-0000-000000000100");

  @Test
  void shouldGrantBasePermissionsToEveryoneAndToNewRolesByDefault() {
    // Todos pueden ver, escribir, reaccionar y entrar a voz salvo silencio u override, así que
    // esos permisos son fijos de @everyone y default de los roles nuevos.
    assertThat(Role.EVERYONE_DEFAULT_PERMISSIONS)
        .containsExactlyInAnyOrder(
            Permission.VIEW_CHANNELS,
            Permission.SEND_MESSAGES,
            Permission.ADD_REACTIONS,
            Permission.CONNECT);
    assertThat(Role.DEFAULT_ROLE_PERMISSIONS)
        .containsExactlyInAnyOrder(
            Permission.VIEW_CHANNELS,
            Permission.SEND_MESSAGES,
            Permission.ADD_REACTIONS,
            Permission.CONNECT);
  }

  @Test
  void shouldCreateRoleNormalizingNameAndColor() {
    Role role = Role.create(SERVER_ID, "  Moderador  ", "#5b6ef5", 2, "mateo");

    assertThat(role.roleId()).isNull();
    assertThat(role.serverId()).isEqualTo(SERVER_ID);
    assertThat(role.name()).isEqualTo("Moderador");
    assertThat(role.color()).isEqualTo("#5B6EF5");
    assertThat(role.position()).isEqualTo(2);
    assertThat(role.createdBy()).isEqualTo("mateo");
    assertThat(role.updatedBy()).isEqualTo("mateo");
    assertThat(role.deletedAt()).isNull();
  }

  @Test
  void shouldRejectBlankName() {
    assertThatThrownBy(() -> Role.create(SERVER_ID, "   ", "#5B6EF5", 0, "mateo"))
        .isInstanceOf(RoleNameInvalidException.class);
  }

  @Test
  void shouldRejectNameLongerThanMaximum() {
    String tooLong = "a".repeat(Role.MAX_NAME_LENGTH + 1);

    assertThatThrownBy(() -> Role.create(SERVER_ID, tooLong, "#5B6EF5", 0, "mateo"))
        .isInstanceOf(RoleNameInvalidException.class);
  }

  @Test
  void shouldRejectColorWithoutHash() {
    assertThatThrownBy(() -> Role.create(SERVER_ID, "Moderador", "5B6EF5", 0, "mateo"))
        .isInstanceOf(RoleColorInvalidException.class);
  }

  @Test
  void shouldRejectColorWithWrongLength() {
    assertThatThrownBy(() -> Role.create(SERVER_ID, "Moderador", "#5B6", 0, "mateo"))
        .isInstanceOf(RoleColorInvalidException.class);
  }

  @Test
  void shouldRejectNullColor() {
    assertThatThrownBy(() -> Role.create(SERVER_ID, "Moderador", null, 0, "mateo"))
        .isInstanceOf(RoleColorInvalidException.class);
  }

  @Test
  void shouldRenameRole() {
    Role role = Role.create(SERVER_ID, "Moderador", "#5B6EF5", 2, "mateo");

    Role renamed = role.rename("Moderación", "lucia");

    assertThat(renamed.name()).isEqualTo("Moderación");
    assertThat(renamed.color()).isEqualTo("#5B6EF5");
    assertThat(renamed.position()).isEqualTo(2);
    assertThat(renamed.updatedBy()).isEqualTo("lucia");
  }

  @Test
  void shouldRecolorRole() {
    Role role = Role.create(SERVER_ID, "Moderador", "#5B6EF5", 2, "mateo");

    Role recolored = role.recolor("#112233", "lucia");

    assertThat(recolored.color()).isEqualTo("#112233");
    assertThat(recolored.name()).isEqualTo("Moderador");
  }

  @Test
  void shouldChangePosition() {
    Role role = Role.create(SERVER_ID, "Moderador", "#5B6EF5", 2, "mateo");

    Role moved = role.withPosition(5, "lucia");

    assertThat(moved.position()).isEqualTo(5);
  }

  @Test
  void shouldMarkDeleted() {
    Role role = Role.create(SERVER_ID, "Moderador", "#5B6EF5", 2, "mateo");

    Role deleted = role.markDeleted("lucia");

    assertThat(deleted.deletedAt()).isNotNull();
    assertThat(deleted.deletedBy()).isEqualTo("lucia");
  }

  @Test
  void shouldNormalizeUsernameOfActor() {
    Role role = Role.create(SERVER_ID, "Moderador", "#5B6EF5", 0, "  Mateo ");

    assertThat(role.createdBy()).isEqualTo("mateo");
  }
}
