package com.discordia.server.domain.model;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.UUID;
import org.junit.jupiter.api.Test;

class MemberRoleTest {

  private static final UUID SERVER_ID = UUID.fromString("00000000-0000-0000-0000-000000000100");

  @Test
  void shouldAssignRoleNormalizingUsernames() {
    MemberRole assignment = MemberRole.assign(SERVER_ID, "  Mateo ", 7L, "  Lucia ");

    assertThat(assignment.serverId()).isEqualTo(SERVER_ID);
    assertThat(assignment.memberUsername()).isEqualTo("mateo");
    assertThat(assignment.roleId()).isEqualTo(7L);
    assertThat(assignment.createdBy()).isEqualTo("lucia");
    assertThat(assignment.updatedBy()).isEqualTo("lucia");
    assertThat(assignment.deletedAt()).isNull();
  }

  @Test
  void shouldRejectInvalidUsername() {
    assertThatThrownBy(() -> MemberRole.assign(SERVER_ID, "ab", 7L, "lucia"))
        .isInstanceOf(IllegalArgumentException.class);
  }

  @Test
  void shouldMarkDeleted() {
    MemberRole assignment = MemberRole.assign(SERVER_ID, "mateo", 7L, "lucia");

    MemberRole deleted = assignment.markDeleted("ana");

    assertThat(deleted.deletedAt()).isNotNull();
    assertThat(deleted.deletedBy()).isEqualTo("ana");
    assertThat(deleted.isActive()).isFalse();
  }

  @Test
  void shouldReviveDeletedAssignmentKeepingCreationAudit() {
    MemberRole assignment = MemberRole.assign(SERVER_ID, "mateo", 7L, "lucia");

    MemberRole revived = assignment.markDeleted("ana").revive("lucia");

    assertThat(revived.isActive()).isTrue();
    assertThat(revived.deletedAt()).isNull();
    assertThat(revived.deletedBy()).isNull();
    assertThat(revived.createdBy()).isEqualTo("lucia");
    assertThat(revived.updatedBy()).isEqualTo("lucia");
  }
}
