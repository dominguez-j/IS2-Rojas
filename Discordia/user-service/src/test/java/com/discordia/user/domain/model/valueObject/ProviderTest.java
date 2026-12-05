package com.discordia.user.domain.model.valueObject;

import static org.junit.jupiter.api.Assertions.*;

import com.discordia.user.domain.exception.InvalidFederatedIdentityException;
import org.junit.jupiter.api.Test;

class ProviderTest {

  @Test
  void shouldNormalizeToLowerCase() {
    assertEquals("google", new Provider("Google").value());
    assertEquals("google", new Provider("  google  ").value());
  }

  @Test
  void shouldRejectBlankValue() {
    assertThrows(InvalidFederatedIdentityException.class, () -> new Provider(" "));
  }

  @Test
  void shouldRejectInvalidCharacters() {
    assertThrows(InvalidFederatedIdentityException.class, () -> new Provider("go ogle!"));
  }
}
