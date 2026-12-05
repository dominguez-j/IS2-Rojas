package com.discordia.bis.application.model;

import static org.assertj.core.api.Assertions.*;

import com.discordia.bis.application.model.valueObject.ThumbnailRecoveryWindow;
import java.time.*;
import org.junit.jupiter.api.Test;

class ThumbnailRecoveryWindowTest {
  @Test
  void allInstancesShareTheSameUtcWindowAndBoundaryChangesIdentity() {
    var before =
        ThumbnailRecoveryWindow.containing(
            Instant.parse("2026-11-02T14:14:59.999999Z"), Duration.ofMinutes(15));
    var same =
        ThumbnailRecoveryWindow.containing(
            Instant.parse("2026-11-02T14:00:00Z"), Duration.ofMinutes(15));
    var next =
        ThumbnailRecoveryWindow.containing(
            Instant.parse("2026-11-02T14:15:00Z"), Duration.ofMinutes(15));
    assertThat(before).isEqualTo(same);
    assertThat(before.startsAt()).isEqualTo(Instant.parse("2026-11-02T14:00:00Z"));
    assertThat(next.taskKey()).isNotEqualTo(before.taskKey());
    assertThatThrownBy(() -> ThumbnailRecoveryWindow.containing(Instant.now(), Duration.ZERO))
        .isInstanceOf(RuntimeException.class);
  }
}
