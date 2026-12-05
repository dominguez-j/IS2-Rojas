package com.discordia.user.domain.model.valueObject;

import static org.assertj.core.api.Assertions.*;

import com.discordia.user.domain.exception.InvalidTextInputException;
import org.junit.jupiter.api.Test;

class ProfileStatusTextTest {
  @Test
  void preservesTextIncludingExplicitEmptyStatusAndUsesValueEquality() {
    assertThat(new ProfileStatusText("")).isEqualTo(new ProfileStatusText(""));
    assertThat(new ProfileStatusText("  playing  ").value()).isEqualTo("  playing  ");
    assertThat(new ProfileStatusText("x".repeat(64)).value()).hasSize(64);
  }

  @Test
  void rejectsInvalidConstructionAtTheDomainBoundary() {
    assertThatThrownBy(() -> new ProfileStatusText(null))
        .isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(() -> new ProfileStatusText("x".repeat(65)))
        .isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(() -> new ProfileStatusText("a\0b"))
        .isInstanceOf(InvalidTextInputException.class);
  }
}
