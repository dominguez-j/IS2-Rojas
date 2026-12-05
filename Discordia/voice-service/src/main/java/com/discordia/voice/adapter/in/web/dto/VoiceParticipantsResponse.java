package com.discordia.voice.adapter.in.web.dto;

import com.discordia.voice.domain.model.VoiceParticipant;
import io.swagger.v3.oas.annotations.media.Schema;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@Schema(
    name = "VoiceParticipantsResponse",
    description = "Participantes conectados a cada canal de voz del servidor.")
public record VoiceParticipantsResponse(List<VoiceChannelParticipants> channels) {

  public record VoiceChannelParticipants(UUID channelId, List<Participant> participants) {}

  public record Participant(
      String username,
      @Schema(description = "Sin micrófono publicado o con el micrófono silenciado") boolean muted,
      @Schema(description = "Ensordecido: no escucha la sala") boolean deafened,
      @Schema(description = "Con la cámara encendida") boolean camera,
      @Schema(description = "Compartiendo pantalla") boolean screenSharing) {}

  public static VoiceParticipantsResponse from(Map<UUID, List<VoiceParticipant>> byChannel) {
    return new VoiceParticipantsResponse(
        byChannel.entrySet().stream()
            .map(
                entry ->
                    new VoiceChannelParticipants(
                        entry.getKey(),
                        entry.getValue().stream()
                            .map(
                                p ->
                                    new Participant(
                                        p.username(),
                                        p.muted(),
                                        p.deafened(),
                                        p.camera(),
                                        p.screenSharing()))
                            .toList()))
            .toList());
  }
}
