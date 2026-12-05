package com.discordia.user.domain.model.valueObject;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import com.discordia.user.domain.exception.InvalidAvatarContentTypeException;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

class AvatarContentTypeTest {
  @ParameterizedTest
  @ValueSource(strings = {"image/png", "image/jpeg", "image/webp"})
  void acceptsSupportedTypes(String value) {
    assertEquals(value, new AvatarContentType(value).value());
  }

  @ParameterizedTest
  @NullAndEmptySource
  @ValueSource(
      strings = {
        " ",
        "image/jpg",
        "image/svg+xml",
        "application/octet-stream",
        "application/pdf",
        "image/PNG",
        "image/*",
        "IMAGE/PNG",
        "image/png\u0000",
        "image/png; charset=utf-8"
      })
  void rejectsUnsupportedTypes(String value) {
    assertThrows(InvalidAvatarContentTypeException.class, () -> new AvatarContentType(value));
  }
}
