package com.discordia.user.domain.model.valueObject;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import com.discordia.user.domain.exception.EmptyAliasException;
import com.discordia.user.domain.exception.InvalidAliasException;
import com.discordia.user.domain.exception.InvalidTextInputException;
import org.junit.jupiter.api.Test;

class AliasTest {
  @Test
  void shouldTrimAliasWithoutChangingCase() {
    assertEquals("Display Name", new Alias("  Display Name  ").value());
  }

  @Test
  void shouldRejectEmptyAndInvalidLength() {
    assertThrows(EmptyAliasException.class, () -> new Alias(null));
    assertThrows(InvalidAliasException.class, () -> new Alias("ab"));
  }

  @Test
  void shouldRejectNullCharacter() {
    assertThrows(InvalidTextInputException.class, () -> new Alias("Display\0Name"));
  }
}
