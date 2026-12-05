package com.discordia.server.domain.model;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

class UsernameTest {
  @Test
  void normalizesAccountReference() {
    assertThat(new Username("  Mateo  ").value()).isEqualTo("mateo");
    assertThat(new ServerMember(null, "Mateo", null).username()).isEqualTo("mateo");
  }

  @ParameterizedTest
  @NullAndEmptySource
  @ValueSource(
      strings = {
        " ",
        "ab",
        "abcdefghijklmnopqrstuvw",
        "a\0bc",
        "123e4567-e89b-12d3-a456-426614174000"
      })
  void rejectsInvalidOrLegacyUuidIdentity(String value) {
    assertThatThrownBy(() -> new Username(value)).isInstanceOf(IllegalArgumentException.class);
  }
}
