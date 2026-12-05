package com.discordia.user.domain.model;

import static org.junit.jupiter.api.Assertions.*;

import com.discordia.user.domain.exception.InvalidFederatedIdentityException;
import com.discordia.user.domain.model.valueObject.Provider;
import com.discordia.user.domain.model.valueObject.Username;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class FederatedIdentityTest {

  @Test
  void shouldLinkIdentityWithGeneratedIdAndTimestamp() {
    Username username = new Username("testuser");

    FederatedIdentity identity =
        FederatedIdentity.link(username, Provider.GOOGLE, "subject-1", "user@example.com");

    assertNotNull(identity.identityId());
    assertEquals(username, identity.username());
    assertEquals(Provider.GOOGLE, identity.provider());
    assertEquals("subject-1", identity.providerSubject());
    assertEquals("user@example.com", identity.email());
    assertNotNull(identity.createdAt());
    assertNull(identity.updatedAt());
  }

  @Test
  void shouldRejectBlankSubject() {
    assertThrows(
        InvalidFederatedIdentityException.class,
        () ->
            new FederatedIdentity(
                UUID.randomUUID(),
                new Username("testuser"),
                Provider.GOOGLE,
                " ",
                "a@b.com",
                Instant.now(),
                null));
  }

  @Test
  void shouldRejectBlankEmail() {
    assertThrows(
        InvalidFederatedIdentityException.class,
        () ->
            new FederatedIdentity(
                UUID.randomUUID(),
                new Username("testuser"),
                Provider.GOOGLE,
                "subject",
                " ",
                Instant.now(),
                null));
  }

  @Test
  void shouldRejectNullCreatedAt() {
    assertThrows(
        InvalidFederatedIdentityException.class,
        () ->
            new FederatedIdentity(
                UUID.randomUUID(),
                new Username("testuser"),
                Provider.GOOGLE,
                "subject",
                "a@b.com",
                null,
                null));
  }
}
