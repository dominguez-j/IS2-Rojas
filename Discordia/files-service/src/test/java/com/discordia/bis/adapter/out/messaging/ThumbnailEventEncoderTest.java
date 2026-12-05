package com.discordia.bis.adapter.out.messaging;

import static org.assertj.core.api.Assertions.*;

import com.discordia.bis.application.exception.InvalidThumbnail;
import com.discordia.bis.support.ThumbnailSamples;
import java.time.Instant;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.mapstruct.factory.Mappers;
import tools.jackson.databind.json.JsonMapper;

class ThumbnailEventEncoderTest {
  @Test
  void successAndFailureUseApprovedContractWithoutNullOutputOrUrls() {
    var json = JsonMapper.builder().build();
    var encoder =
        new ThumbnailEventEncoderImpl(Mappers.getMapper(ThumbnailMessageMapper.class), json);
    var job = ThumbnailSamples.job();
    var success =
        json.readValue(
            encoder.encode(job.available(ThumbnailSamples.output(job), Instant.now())), Map.class);
    assertThat(success)
        .containsEntry("event_type", "AvatarThumbnailCompleted.v1")
        .containsEntry("outcome", "AVAILABLE")
        .containsEntry("thumbnail_object", job.destinationObject())
        .containsEntry("content_type", "image/webp")
        .doesNotContainKey("reason");
    var failure =
        json.readValue(encoder.encode(job.failed("OUTPUT_TOO_LARGE", Instant.now())), Map.class);
    assertThat(failure)
        .containsOnlyKeys(
            "event_id", "event_type", "upload_id", "completed_at", "outcome", "reason")
        .containsEntry("outcome", "FAILED")
        .containsEntry("reason", "OUTPUT_TOO_LARGE");
    assertThatThrownBy(() -> encoder.encode(job)).isInstanceOf(InvalidThumbnail.class);
  }

  @Test
  void serverIconThumbnailsUseTheirOwnEventType() {
    var json = JsonMapper.builder().build();
    var encoder =
        new ThumbnailEventEncoderImpl(Mappers.getMapper(ThumbnailMessageMapper.class), json);
    var job = ThumbnailSamples.serverIconJob();

    var success =
        json.readValue(
            encoder.encode(job.available(ThumbnailSamples.output(job), Instant.now())), Map.class);

    assertThat(success)
        .containsEntry("event_type", "ServerIconThumbnailCompleted.v1")
        .containsEntry("thumbnail_object", job.destinationObject());
  }
}
