package com.discordia.user.domain.model.valueObject;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import com.discordia.user.domain.exception.EmptyProfileUpdateException;
import org.junit.jupiter.api.Test;

class UserProfileChangesTest {
  @Test
  void shouldContainOnlyProvidedChanges() {
    UserProfileChanges changes =
        new UserProfileChanges(new Alias("New Alias"), null, UserProfileState.IDLE, null);

    assertEquals("New Alias", changes.alias().value());
    assertEquals(UserProfileState.IDLE, changes.state());
  }

  @Test
  void shouldRejectAnEmptyPatch() {
    assertThrows(
        EmptyProfileUpdateException.class, () -> new UserProfileChanges(null, null, null, null));
  }
}
