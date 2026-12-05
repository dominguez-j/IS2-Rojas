package com.discordia.gateway.auth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;

class VerifiedUserTest {

  @Test
  void normalizesUsernameAsAuthenticationIdentity() {
    assertThat(new VerifiedUser("  Mateo  ").username()).isEqualTo("mateo");
    assertThat(new VerifiedUser("Mateo", PlatformRole.STAFF).role()).isEqualTo(PlatformRole.STAFF);
  }

  @Test
  void rejectsInvalidUsername() {
    assertThatThrownBy(() -> new VerifiedUser(null)).isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(() -> new VerifiedUser("ab")).isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(() -> new VerifiedUser("user\0name"))
        .isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(() -> new VerifiedUser("mateo", null))
        .isInstanceOf(IllegalArgumentException.class);
  }
}
