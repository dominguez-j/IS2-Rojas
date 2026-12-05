package com.discordia.server.domain.model;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Instant;
import org.junit.jupiter.api.Test;

class ServerIconFileDeletionTest {

  private static final Instant NOW = Instant.parse("2026-11-21T12:00:00.123456789Z");

  @Test
  void waitsUntilTheUploadUrlCannotBeUsedAnymore() {
    var upload = ServerIconUploadTest.pending(NOW);

    var deletion = ServerIconFileDeletion.requested(upload, ServerIconFileDeletion.REPLACED, NOW);

    assertThat(deletion.uploadId()).isEqualTo(upload.uploadId());
    assertThat(deletion.serverId()).isEqualTo(upload.serverId());
    assertThat(deletion.notBefore()).isEqualTo(Instant.parse("2026-11-21T12:11:00.123456Z"));
    assertThat(deletion.requestNo()).isEqualTo(1);
    assertThat(deletion.isCompleted()).isFalse();
  }

  @Test
  void retriesKeepTheIdentityAndCompletionsAreIdempotent() {
    var deletion =
        ServerIconFileDeletion.requested(
            ServerIconUploadTest.pending(NOW), ServerIconFileDeletion.EXPIRED, NOW);
    var later = NOW.plusSeconds(900);

    var retried = deletion.retry(later);
    assertThat(retried.deletionId()).isEqualTo(deletion.deletionId());
    assertThat(retried.notBefore()).isEqualTo(deletion.notBefore());
    assertThat(retried.requestNo()).isEqualTo(2);

    var completed = retried.complete(1, later);
    assertThat(completed.isCompleted()).isTrue();
    assertThat(completed.complete(2, later.plusSeconds(1))).isEqualTo(completed);
    assertThatThrownBy(() -> retried.complete(3, later))
        .isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(() -> retried.complete(0, later))
        .isInstanceOf(IllegalArgumentException.class);
  }
}
