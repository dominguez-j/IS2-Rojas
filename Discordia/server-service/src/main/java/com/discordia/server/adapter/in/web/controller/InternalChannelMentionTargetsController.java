package com.discordia.server.adapter.in.web.controller;

import com.discordia.server.adapter.in.web.dto.channel.InternalChannelMentionTargetsResponse;
import com.discordia.server.adapter.in.web.dto.channel.InternalMentionTargetResponse;
import com.discordia.server.adapter.in.web.openapi.InternalServiceOperation;
import com.discordia.server.adapter.in.web.openapi.ProblemResponse;
import com.discordia.server.application.command.channel.ListChannelMentionTargetsCommand;
import com.discordia.server.application.port.in.channel.ListChannelMentionTargetsUseCase;
import com.discordia.server.application.result.channel.ChannelMentionTargets;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequiredArgsConstructor
@Tag(
    name = "Internal Mentions",
    description = "Directorio de menciones consumido internamente por Messaging.")
public class InternalChannelMentionTargetsController {

  private final ListChannelMentionTargetsUseCase listChannelMentionTargetsUseCase;

  @GetMapping("/internal/servers/channels/{channelId}/mention-targets")
  @InternalServiceOperation(
      summary = "Listar los destinos de mención de un canal",
      description =
          "Devuelve los miembros que pueden ver el canal, los roles mencionables y si el autor "
              + "puede usar @everyone. Requiere la credencial interna compartida con Messaging.")
  @ApiResponse(
      responseCode = "200",
      description = "Directorio de menciones resuelto",
      content =
          @Content(
              mediaType = "application/json",
              schema = @Schema(implementation = InternalChannelMentionTargetsResponse.class)))
  @ApiResponse(
      responseCode = "401",
      description = "Credencial interna inválida",
      content = @Content)
  @ProblemResponse(code = "403", description = "El usuario no puede ver el canal")
  @ProblemResponse(code = "404", description = "No existe el canal o el servidor")
  @ProblemResponse(code = "422", description = "El username tiene un formato inválido")
  public ResponseEntity<InternalChannelMentionTargetsResponse> listMentionTargets(
      @PathVariable UUID channelId, @RequestParam String username) {

    ChannelMentionTargets targets =
        listChannelMentionTargetsUseCase.execute(
            new ListChannelMentionTargetsCommand(channelId, username));

    return ResponseEntity.ok(
        new InternalChannelMentionTargetsResponse(
            targets.channelId(),
            targets.serverId(),
            targets.canMentionEveryone(),
            targets.roles(),
            targets.members().stream()
                .map(member -> new InternalMentionTargetResponse(member.username(), member.roles()))
                .toList()));
  }
}
