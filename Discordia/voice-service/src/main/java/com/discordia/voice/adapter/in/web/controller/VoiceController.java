package com.discordia.voice.adapter.in.web.controller;

import com.discordia.voice.adapter.in.web.dto.VoiceParticipantsResponse;
import com.discordia.voice.adapter.in.web.dto.VoiceTokenResponse;
import com.discordia.voice.application.port.in.JoinVoiceChannelUseCase;
import com.discordia.voice.application.port.in.ListVoiceParticipantsUseCase;
import com.discordia.voice.domain.model.VoiceAccess;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.UUID;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** API de canales de voz, publicada por el gateway bajo /api/v1/voice. */
@RestController
@RequestMapping("/api/v1/voice/servers/{serverId}")
@Tag(name = "Voz", description = "Canales de voz sobre LiveKit")
@SecurityRequirement(name = "bearerAuth")
public class VoiceController {

  private final JoinVoiceChannelUseCase joinVoiceChannel;
  private final ListVoiceParticipantsUseCase listVoiceParticipants;

  public VoiceController(
      JoinVoiceChannelUseCase joinVoiceChannel,
      ListVoiceParticipantsUseCase listVoiceParticipants) {
    this.joinVoiceChannel = joinVoiceChannel;
    this.listVoiceParticipants = listVoiceParticipants;
  }

  @PostMapping("/channels/{channelId}/token")
  @Operation(summary = "Obtener el acceso a la sala de LiveKit de un canal de voz")
  @ApiResponse(responseCode = "200", description = "URL y token para conectarse")
  @ApiResponse(responseCode = "403", description = "El usuario no es miembro del servidor")
  @ApiResponse(responseCode = "404", description = "El canal no es un canal de voz del servidor")
  public VoiceTokenResponse join(
      @PathVariable UUID serverId, @PathVariable UUID channelId, @AuthenticationPrincipal Jwt jwt) {
    VoiceAccess access =
        joinVoiceChannel.join(serverId, channelId, jwt.getSubject(), jwt.getTokenValue());
    return new VoiceTokenResponse(access.url(), access.token());
  }

  @GetMapping("/participants")
  @Operation(summary = "Listar quién está conectado a cada canal de voz del servidor")
  @ApiResponse(responseCode = "200", description = "Participantes por canal de voz")
  @ApiResponse(responseCode = "403", description = "El usuario no es miembro del servidor")
  public VoiceParticipantsResponse participants(
      @PathVariable UUID serverId, @AuthenticationPrincipal Jwt jwt) {
    return VoiceParticipantsResponse.from(
        listVoiceParticipants.participants(serverId, jwt.getTokenValue()));
  }
}
