package com.discordia.server.domain.model;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class ModerationAuditEntryTest {

  private static final UUID SERVER_ID = UUID.fromString("00000000-0000-0000-0000-000000000001");
  private static final Instant NOW = Instant.parse("2026-10-06T12:00:00Z");

  @Test
  void shouldNormalizeActorAndTarget() {
    ModerationAuditEntry entry =
        ModerationAuditEntry.of(SERVER_ID, "  Mateo ", ModerationAction.BAN, " Lucia ", NOW);

    assertThat(entry.actor()).isEqualTo("mateo");
    assertThat(entry.target()).isEqualTo("lucia");
    assertThat(entry.roleName()).isNull();
    assertThat(entry.action()).isEqualTo(ModerationAction.BAN);
    assertThat(entry.createdAt()).isEqualTo(NOW);
  }

  @Test
  void shouldBuildARoleEntryWithoutATarget() {
    ModerationAuditEntry entry =
        ModerationAuditEntry.forRole(
            SERVER_ID, "mateo", ModerationAction.ROLE_CREATED, " Mod ", NOW);

    assertThat(entry.target()).isNull();
    assertThat(entry.roleName()).isEqualTo("Mod");
    assertThat(entry.action()).isEqualTo(ModerationAction.ROLE_CREATED);
  }

  @Test
  void shouldBuildAMemberRoleEntryWithBothTargetAndRole() {
    ModerationAuditEntry entry =
        ModerationAuditEntry.forMemberRole(
            SERVER_ID, "mateo", ModerationAction.ROLE_ASSIGNED, "Moderador", "Lucia", NOW);

    assertThat(entry.roleName()).isEqualTo("Moderador");
    assertThat(entry.target()).isEqualTo("lucia");
    assertThat(entry.action()).isEqualTo(ModerationAction.ROLE_ASSIGNED);
  }

  @Test
  void shouldRoundTripTheActionCode() {
    for (ModerationAction action : ModerationAction.values()) {
      assertThat(ModerationAction.fromCode(action.code())).isEqualTo(action);
    }
  }

  @Test
  void shouldRejectAnUnknownActionCode() {
    assertThatThrownBy(() -> ModerationAction.fromCode("explode"))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("explode");
  }
}
