package com.discordia.user.adapter.out.security;

import static org.junit.jupiter.api.Assertions.*;

import com.discordia.user.domain.exception.InvalidPasswordException;
import org.junit.jupiter.api.Test;

class BCryptPasswordHasherTest {

  private final BCryptPasswordHasher hasher = new BCryptPasswordHasher();

  @Test
  void shouldHashRawPassword() {
    String raw = "Password123";

    String hash = hasher.hash(raw);

    assertNotNull(hash);
    assertNotEquals(raw, hash);
    assertTrue(hash.startsWith("$2"));
  }

  @Test
  void shouldGenerateDifferentHashesForSamePassword() {
    String raw = "Password123";

    assertNotEquals(hasher.hash(raw), hasher.hash(raw));
  }

  @Test
  void shouldMatchPasswordAgainstItsHash() {
    String raw = "Password123";

    assertTrue(hasher.matches(raw, hasher.hash(raw)));
  }

  @Test
  void shouldNotMatchWrongPassword() {
    String raw = "Password123";
    String hash = hasher.hash(raw);

    assertFalse(hasher.matches("WrongPass123", hash));
  }

  @Test
  void shouldRejectPasswordLongerThanBcryptLimit() {
    String raw = "á".repeat(37);

    assertThrows(InvalidPasswordException.class, () -> hasher.hash(raw));
  }

  @Test
  void shouldNotMatchPasswordLongerThanBcryptLimit() {
    String raw = "á".repeat(37);

    assertFalse(hasher.matches(raw, hasher.hash("Password123")));
  }
}
