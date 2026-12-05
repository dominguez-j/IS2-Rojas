package com.discordia.user.domain.model.valueObject;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import com.discordia.user.domain.exception.EmptyCreationDateException;
import java.time.Instant;
import org.junit.jupiter.api.Test;

class CreationDateTest {
  @Test
  void shouldRetainDateAndRejectNull() {
    Instant now = Instant.parse("2026-09-29T12:00:00Z");
    assertEquals(now, new CreationDate(now).value());
    assertThrows(EmptyCreationDateException.class, () -> new CreationDate(null));
  }
}
