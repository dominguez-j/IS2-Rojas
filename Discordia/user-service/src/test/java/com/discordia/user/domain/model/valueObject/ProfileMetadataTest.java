package com.discordia.user.domain.model.valueObject;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.time.Instant;
import org.junit.jupiter.api.Test;

class ProfileMetadataTest {
  @Test
  void shouldCreateUpdatedCopies() {
    Instant created = Instant.parse("2026-09-29T12:00:00Z");
    Instant updated = created.plusSeconds(1);
    ProfileMetadata metadata = new ProfileMetadata(new CreationDate(created), null, null);

    ProfileMetadata changed = metadata.updatedAt(updated);

    assertNull(metadata.updatedAt());
    assertEquals(updated, changed.updatedAt());
  }

  @Test
  void shouldRejectMissingCreationDate() {
    assertThrows(IllegalArgumentException.class, () -> new ProfileMetadata(null, null, null));
  }
}
