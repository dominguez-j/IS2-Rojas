package com.discordia.server.adapter.out.security;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.HashSet;
import java.util.Set;
import org.junit.jupiter.api.Test;

class SecureRandomInvitationTokenGeneratorTest {
  private final SecureRandomInvitationTokenGenerator generator =
      new SecureRandomInvitationTokenGenerator();

  @Test
  void generatesUrlSafeTokensOf32Characters() {
    assertThat(generator.generate()).matches("^[A-Za-z0-9_-]{32}$");
  }

  @Test
  void generatesDifferentTokensEachTime() {
    Set<String> tokens = new HashSet<>();
    for (int i = 0; i < 100; i++) {
      tokens.add(generator.generate());
    }
    assertThat(tokens).hasSize(100);
  }

  @Test
  void hashOfGeneratedTokenFitsTheStoredColumn() {
    String hash = new Sha256InvitationTokenHasher().hash(generator.generate());
    assertThat(hash).hasSize(64).matches("^[0-9a-f]+$");
  }
}
