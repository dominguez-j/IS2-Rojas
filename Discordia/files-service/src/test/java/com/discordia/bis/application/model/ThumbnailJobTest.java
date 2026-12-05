package com.discordia.bis.application.model;

import static org.assertj.core.api.Assertions.*;

import com.discordia.bis.application.exception.InvalidThumbnail;
import com.discordia.bis.application.model.valueObject.*;
import com.discordia.bis.domain.model.valueObject.ObjectVersion;
import com.discordia.bis.domain.model.valueObject.UploadKind;
import com.discordia.bis.support.ThumbnailSamples;
import java.time.Instant;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

class ThumbnailJobTest {
  @Test
  void snapshotRoundTripsAndTerminalStateCannotBeReopened() {
    var job = ThumbnailSamples.job();
    var terminal =
        job.writing()
            .available(
                ThumbnailSamples.output(job), Instant.parse("2026-10-30T12:00:00.123456789Z"));
    var json = JsonMapper.builder().build();
    assertThat(json.readValue(json.writeValueAsString(terminal), ThumbnailJob.class))
        .isEqualTo(terminal);
    assertThat(terminal.completedAt()).contains(Instant.parse("2026-10-30T12:00:00.123456Z"));
    assertThatThrownBy(terminal::writing).isInstanceOf(InvalidThumbnail.class);
    assertThatThrownBy(() -> terminal.failed("FAILURE", Instant.now()))
        .isInstanceOf(InvalidThumbnail.class);
    assertThat(terminal.eventId()).isEqualTo(job.eventId());
  }

  @Test
  void rejectsContradictoryStatesAndBudgets() {
    var job = ThumbnailSamples.job();
    assertThatThrownBy(() -> job.toBuilder().state(ThumbnailState.AVAILABLE).build())
        .isInstanceOf(InvalidThumbnail.class);
    assertThatThrownBy(() -> job.toBuilder().reason(Optional.of("FAILED")).build())
        .isInstanceOf(InvalidThumbnail.class);
    assertThatThrownBy(() -> new ThumbnailRecipe(257, 80, 300000))
        .isInstanceOf(InvalidThumbnail.class);
    assertThatThrownBy(() -> new ThumbnailRecipe(256, 0, 300000))
        .isInstanceOf(InvalidThumbnail.class);
    assertThatThrownBy(() -> new ThumbnailRecipe(256, 80, 300001))
        .isInstanceOf(InvalidThumbnail.class);
    assertThat(job.failed("OUTPUT_TOO_LARGE", Instant.now()).state())
        .isEqualTo(ThumbnailState.FAILED);
    assertThat(job.cancelled(Instant.now()).output()).isEmpty();
  }

  @Test
  void contentDefensivelyCopiesBytesAndDoesNotPrintThem() {
    byte[] bytes = {1, 2, 3};
    var content = new ThumbnailContent(bytes, 1, 1);
    bytes[0] = 9;
    var copy = content.bytes();
    copy[1] = 9;
    assertThat(content.bytes()).containsExactly((byte) 1, (byte) 2, (byte) 3);
    var same = new ThumbnailContent(new byte[] {1, 2, 3}, 1, 1);
    assertThat(content).isEqualTo(same);
    assertThat(content.hashCode()).isEqualTo(same.hashCode());
    assertThat(content.toString()).isEqualTo("ThumbnailContent[redacted]");
  }

  @Test
  void deducesTheKindFromTheOriginalAndRequiresMatchingLocations() {
    var avatar = ThumbnailSamples.job();
    var icon = ThumbnailSamples.serverIconJob();
    assertThat(avatar.kind()).isEqualTo(UploadKind.AVATAR);
    assertThat(icon.kind()).isEqualTo(UploadKind.SERVER_ICON);

    var id = icon.uploadId();
    // Original de un ícono con fuente de avatar: no es la misma familia.
    assertThatThrownBy(
            () ->
                icon.toBuilder()
                    .source(new ObjectVersion("validated-bucket", "avatars/" + id, 202))
                    .build())
        .isInstanceOf(InvalidThumbnail.class);
    // Los emojis no generan miniatura.
    assertThatThrownBy(
            () ->
                icon.toBuilder()
                    .original(new ObjectVersion("pending-bucket", "pending/emojis/" + id, 101))
                    .source(new ObjectVersion("validated-bucket", "emojis/" + id, 202))
                    .build())
        .isInstanceOf(InvalidThumbnail.class);
  }
}
