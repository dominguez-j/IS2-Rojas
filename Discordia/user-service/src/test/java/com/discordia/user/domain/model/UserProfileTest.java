package com.discordia.user.domain.model;

import static com.discordia.user.TestIds.ONE;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.discordia.user.domain.model.valueObject.Alias;
import com.discordia.user.domain.model.valueObject.CreationDate;
import com.discordia.user.domain.model.valueObject.Description;
import com.discordia.user.domain.model.valueObject.ProfileMetadata;
import com.discordia.user.domain.model.valueObject.UserProfileChanges;
import com.discordia.user.domain.model.valueObject.UserProfileState;
import com.discordia.user.domain.model.valueObject.Username;
import java.time.Instant;
import org.junit.jupiter.api.Test;

class UserProfileTest {
  @Test
  void shouldProtectIdentityAndApplyProfileChanges() {
    Instant created = Instant.parse("2026-09-29T12:00:00Z");
    Instant changed = created.plusSeconds(1);
    UserProfile profile = profile(created);

    profile.changeAlias(new Alias("New Alias"), changed);
    profile.changeDescription(new Description(" New description "), changed);
    profile.changeState(UserProfileState.IDLE, changed);

    assertEquals(ONE, profile.profileId());
    assertEquals(new Username("testuser"), profile.username());
    assertEquals("New Alias", profile.alias().value());
    assertEquals("New description", profile.description().value());
    assertEquals(UserProfileState.IDLE, profile.state());
    assertEquals(changed, profile.metadata().updatedAt());
    assertTrue(profile.isEnabled());
  }

  @Test
  void shouldDisableProfile() {
    Instant now = Instant.parse("2026-09-29T12:00:00Z");
    UserProfile profile = profile(now);
    profile.disable(now.plusSeconds(1));
    assertFalse(profile.isEnabled());
  }

  @Test
  void shouldPatchMutableFieldsAndMetadataWithoutChangingIdentity() {
    Instant created = Instant.parse("2026-09-29T12:00:00Z");
    Instant changed = created.plusSeconds(60);
    UserProfile profile = profile(created);

    profile.update(
        new UserProfileChanges(
            new Alias("New Alias"),
            new Description(" New description "),
            UserProfileState.IDLE,
            null),
        changed);

    assertEquals(ONE, profile.profileId());
    assertEquals(new Username("testuser"), profile.username());
    assertEquals("New Alias", profile.alias().value());
    assertEquals("New description", profile.description().value());
    assertEquals(UserProfileState.IDLE, profile.state());
    assertEquals(created, profile.metadata().createdAt().value());
    assertEquals(changed, profile.metadata().updatedAt());
  }

  @Test
  void invalidUpdateTimeDoesNotPartiallyMutateTheAggregate() {
    var created = Instant.parse("2026-09-29T12:00:00Z");
    var profile = profile(created);
    var alias = profile.alias();
    org.junit.jupiter.api.Assertions.assertThrows(
        NullPointerException.class, () -> profile.changeAlias(new Alias("Changed"), null));
    org.junit.jupiter.api.Assertions.assertThrows(
        NullPointerException.class,
        () -> profile.changeDescription(new Description("Changed"), null));
    org.junit.jupiter.api.Assertions.assertThrows(
        NullPointerException.class, () -> profile.changeState(UserProfileState.IDLE, null));
    org.junit.jupiter.api.Assertions.assertThrows(
        NullPointerException.class,
        () -> profile.update(new UserProfileChanges(new Alias("Changed"), null, null, ""), null));
    assertEquals(alias, profile.alias());
    assertEquals("", profile.description().value());
    assertEquals(UserProfileState.ONLINE, profile.state());
    org.junit.jupiter.api.Assertions.assertNull(profile.metadata().updatedAt());
  }

  @Test
  void statusTextInvariantAlsoAppliesOutsideHttpAndEmptyTextClearsIt() {
    var created = Instant.parse("2026-09-29T12:00:00Z");
    var profile = profile(created);
    profile.update(new UserProfileChanges(null, null, null, "Playing"), created.plusSeconds(1));
    assertEquals("Playing", profile.statusText());
    profile.update(new UserProfileChanges(null, null, null, ""), created.plusSeconds(2));
    assertEquals("", profile.statusText());
    org.junit.jupiter.api.Assertions.assertThrows(
        IllegalArgumentException.class,
        () -> new UserProfileChanges(null, null, null, "x".repeat(65)));
    assertEquals("", profile.statusText());
  }

  @Test
  void constructorProtectsRequiredFields() {
    var created = Instant.parse("2026-09-29T12:00:00Z");
    org.junit.jupiter.api.Assertions.assertThrows(
        NullPointerException.class,
        () ->
            new UserProfile(
                null,
                new Username("testuser"),
                new Alias("User"),
                new Description(""),
                UserProfileState.ONLINE,
                "",
                new ProfileMetadata(new CreationDate(created), null, null)));
    org.junit.jupiter.api.Assertions.assertThrows(
        IllegalArgumentException.class,
        () ->
            new UserProfile(
                ONE,
                new Username("testuser"),
                new Alias("User"),
                new Description(""),
                UserProfileState.ONLINE,
                "x".repeat(65),
                new ProfileMetadata(new CreationDate(created), null, null)));
  }

  private UserProfile profile(Instant created) {
    return new UserProfile(
        ONE,
        new Username("testuser"),
        new Alias("Test User"),
        new Description(""),
        UserProfileState.ONLINE,
        "",
        new ProfileMetadata(new CreationDate(created), null, null));
  }
}
