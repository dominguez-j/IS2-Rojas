package com.discordia.user.domain.policy;

import static org.junit.jupiter.api.Assertions.*;

import java.util.List;
import org.junit.jupiter.api.Test;

class FederatedUsernamePolicyTest {

  @Test
  void shouldDeriveUsernameFromEmailLocalPart() {
    List<String> candidates = FederatedUsernamePolicy.candidates("John.Doe@example.com");

    assertEquals("john.doe", candidates.getFirst());
  }

  @Test
  void shouldSanitizeInvalidCharacters() {
    List<String> candidates = FederatedUsernamePolicy.candidates("jöhn+tag@example.com");

    assertEquals("jhntag", candidates.getFirst());
  }

  @Test
  void shouldPadShortLocalParts() {
    List<String> candidates = FederatedUsernamePolicy.candidates("ab@example.com");

    assertEquals("userab", candidates.getFirst());
  }

  @Test
  void shouldTruncateLongLocalParts() {
    List<String> candidates =
        FederatedUsernamePolicy.candidates("averyveryverylonglocalpart@example.com");

    assertEquals(22, candidates.getFirst().length());
  }

  @Test
  void shouldGenerateSuffixedCandidatesAndRandomFallback() {
    List<String> candidates = FederatedUsernamePolicy.candidates("john@example.com", 3);

    assertEquals("john", candidates.get(0));
    assertEquals("john-1", candidates.get(1));
    assertEquals("john-2", candidates.get(2));
    assertTrue(candidates.get(3).startsWith("user-"));
  }
}
