package com.discordia.voice.adapter.in.web.dto;

import com.discordia.voice.domain.model.PrivateCall;
import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Instant;
import java.util.UUID;

@Schema(
    name = "CallResponse",
    description = "Llamada privada entre dos participantes de una conversación directa.")
public record CallResponse(
    UUID callId,
    UUID conversationId,
    String caller,
    String callee,
    @Schema(description = "RINGING, ACTIVE, REJECTED, MISSED o ENDED") String status,
    boolean video,
    Instant createdAt) {

  public static CallResponse from(PrivateCall call) {
    return new CallResponse(
        call.callId(),
        call.conversationId(),
        call.caller(),
        call.callee(),
        call.status().name(),
        call.video(),
        call.createdAt());
  }
}
