package com.discordia.user.domain.model;

import static com.discordia.user.TestUsernames.TEST_USER;
import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.Test;

class UserTest {

  @Test
  void shouldCreateNewUserWithUsernameAsIdentity() {
    User user = new User("test@example.com", "testuser", "Password123");

    assertEquals("test@example.com", user.email());
    assertEquals(TEST_USER, user.username());
    assertEquals("Password123", user.password());
    assertNotNull(user.createdAt());
    assertNull(user.updatedAt());
    assertNull(user.updatedBy());
    assertNull(user.deletedAt());
    assertNull(user.deletedBy());
  }
}
