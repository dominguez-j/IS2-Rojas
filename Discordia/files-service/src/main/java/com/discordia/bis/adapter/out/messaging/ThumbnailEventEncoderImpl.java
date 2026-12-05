package com.discordia.bis.adapter.out.messaging;

import com.discordia.bis.application.exception.InvalidThumbnail;
import com.discordia.bis.application.model.valueObject.*;
import com.discordia.bis.application.port.out.ThumbnailEventEncoder;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;
import tools.jackson.databind.json.JsonMapper;

/** Codifica únicamente resultados publicables del contrato de TN. */
@Component
@RequiredArgsConstructor
@ConditionalOnProperty(name = "bis.thumbnail.enabled", havingValue = "true")
public final class ThumbnailEventEncoderImpl implements ThumbnailEventEncoder {
  private final ThumbnailMessageMapper mapper;
  private final JsonMapper json;

  @Override
  public String encode(ThumbnailJob job) {
    if (job.state() != ThumbnailState.AVAILABLE && job.state() != ThumbnailState.FAILED)
      throw new InvalidThumbnail();
    return json.writeValueAsString(mapper.toMessage(job));
  }
}
