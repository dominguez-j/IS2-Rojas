package com.discordia.user.domain.model.valueObject;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import com.discordia.user.domain.exception.EmptyEmailException;
import com.discordia.user.domain.exception.InvalidEmailException;
import com.discordia.user.domain.exception.InvalidTextInputException;
import org.junit.jupiter.api.Test;

class EmailTest {
  @Test
  void shouldSanitizeEmail() {
    assertEquals("owner@example.com", new Email("  Owner@Example.COM ").value());
  }

  @Test
  void shouldRejectEmptyAndInvalidEmail() {
    assertThrows(EmptyEmailException.class, () -> new Email(""));
    assertThrows(InvalidEmailException.class, () -> new Email("invalid"));
  }

  @Test
  void shouldAcceptEmailWithMaxLength() {
    String email = emailWithLength(Email.MAX_LENGTH);

    assertEquals(email, new Email(email).value());
  }

  @Test
  void shouldRejectEmailLongerThanMaxLength() {
    String email = emailWithLength(Email.MAX_LENGTH + 1);

    assertThrows(InvalidEmailException.class, () -> new Email(email));
  }

  @Test
  void shouldMeasureLengthAfterStripping() {
    String email = emailWithLength(Email.MAX_LENGTH);

    assertEquals(email, new Email("  " + email + "  ").value());
  }

  @Test
  void shouldRejectNullCharacter() {
    assertThrows(InvalidTextInputException.class, () -> new Email("owner\0@example.com"));
  }

  static String emailWithLength(int length) {
    String domain = "@example.com";
    return "a".repeat(length - domain.length()) + domain;
  }
}
