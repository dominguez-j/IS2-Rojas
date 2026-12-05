package com.discordia.bis.adapter.out.messaging;

import com.discordia.bis.application.port.out.ContractVault;
import com.discordia.bis.application.port.out.MessageUploadConfirmationEncoder;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;
import tools.jackson.databind.json.JsonMapper;

@Component
@RequiredArgsConstructor
@ConditionalOnProperty(name = "bis.message-upload.confirmation.enabled", havingValue = "true")
public final class MessageUploadConfirmationEncoderImpl
    implements MessageUploadConfirmationEncoder {
  private final JsonMapper json;

  @Override
  public String encode(UUID uploadId, long generation, Instant confirmedAt) {
    return json.writeValueAsString(
        Map.of(
            "event_type", ContractVault.ATTACHMENT_CONFIRMATION_EVENT,
            "event_id", uploadId.toString(),
            "upload_id", uploadId.toString(),
            "generation", generation,
            "confirmed_at", confirmedAt.toString()));
  }

  @Override
  public String encodeClosed(UUID uploadId) {
    return json.writeValueAsString(
        Map.of(
            "event_type",
            ContractVault.ATTACHMENT_REPLAY_CLOSED_EVENT,
            "upload_id",
            uploadId.toString()));
  }
}
