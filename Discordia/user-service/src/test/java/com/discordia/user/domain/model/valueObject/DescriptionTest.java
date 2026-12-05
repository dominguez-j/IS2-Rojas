package com.discordia.user.domain.model.valueObject;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import com.discordia.user.domain.exception.InvalidTextInputException;
import com.discordia.user.domain.exception.TooLargeDescriptionException;
import org.junit.jupiter.api.Test;

class DescriptionTest {
  @Test
  void shouldSanitizeNullAndWhitespace() {
    assertEquals("", new Description(null).value());
    assertEquals("About me", new Description("  About me  ").value());
  }

  @Test
  void shouldRejectDescriptionOverLimit() {
    assertThrows(TooLargeDescriptionException.class, () -> new Description("a".repeat(2001)));
  }

  @Test
  void shouldRejectNullCharacter() {
    assertThrows(InvalidTextInputException.class, () -> new Description("About\0me"));
  }
}
