package com.discordia.user.domain.model.valueObject;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import com.discordia.user.domain.exception.EmptyUsernameException;
import com.discordia.user.domain.exception.InvalidTextInputException;
import com.discordia.user.domain.exception.InvalidUsernameException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class UsernameTest {
  @Test
  void shouldSanitizeUsername() {
    assertEquals("testuser", new Username("  TestUser  ").value());
  }

  @Test
  void shouldRejectEmptyAndInvalidLength() {
    assertThrows(EmptyUsernameException.class, () -> new Username("  "));
    assertThrows(InvalidUsernameException.class, () -> new Username("ab"));
  }

  @ParameterizedTest
  @ValueSource(ints = {Username.MIN_LENGTH, Username.MAX_LENGTH})
  void shouldAcceptLengthLimits(int length) {
    assertEquals(length, new Username("a".repeat(length)).value().length());
  }

  @ParameterizedTest
  @ValueSource(ints = {Username.MIN_LENGTH - 1, Username.MAX_LENGTH + 1})
  void shouldRejectLengthsOutsideLimits(int length) {
    assertThrows(InvalidUsernameException.class, () -> new Username("a".repeat(length)));
  }

  @Test
  void shouldMeasureLengthAfterStripping() {
    String padded = "  " + "a".repeat(Username.MAX_LENGTH) + "  ";

    assertEquals(Username.MAX_LENGTH, new Username(padded).value().length());
  }

  @Test
  void shouldRejectNullCharacter() {
    assertThrows(InvalidTextInputException.class, () -> new Username("user\0name"));
  }

  @Test
  void shouldCountCodePointsInsteadOfUtf16Units() {
    String twoCodePoints = "a\uD83D\uDE00";

    assertThrows(InvalidUsernameException.class, () -> new Username(twoCodePoints));
  }
}
