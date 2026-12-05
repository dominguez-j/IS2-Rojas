package com.discordia.server.adapter.in.web.controller;

import com.discordia.server.adapter.in.web.dto.channel.InternalChannelAuthorizationResponse;
import com.discordia.server.adapter.in.web.openapi.InternalServiceOperation;
import com.discordia.server.adapter.in.web.openapi.ProblemResponse;
import com.discordia.server.application.command.channel.GetChannelAuthorizationCommand;
import com.discordia.server.application.port.in.channel.GetChannelAuthorizationUseCase;
import com.discordia.server.application.result.channel.ChannelAuthorization;
import com.discordia.server.domain.model.Permission;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.List;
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
    name = "Internal Channel Authorization",
    description = "Autorización de canales consumida internamente por Messaging.")
public class InternalChannelAuthorizationController {

  private final GetChannelAuthorizationUseCase getChannelAuthorizationUseCase;

  @GetMapping("/internal/servers/channels/{channelId}/authorization")
  @InternalServiceOperation(
      summary = "Consultar la autorización de un usuario sobre un canal",
      description =
          "Devuelve el servidor, el tipo de canal y los permisos efectivos del usuario. "
              + "Requiere la credencial interna compartida con Messaging.")
  @ApiResponse(
      responseCode = "200",
      description = "Autorización resuelta",
      content =
          @Content(
              mediaType = "application/json",
              schema = @Schema(implementation = InternalChannelAuthorizationResponse.class)))
  @ApiResponse(
      responseCode = "401",
      description = "Credencial interna inválida",
      content = @Content)
  @ProblemResponse(code = "404", description = "No existe un canal con ese id")
  @ProblemResponse(code = "422", description = "El username tiene un formato inválido")
  public ResponseEntity<InternalChannelAuthorizationResponse> getChannelAuthorization(
      @PathVariable UUID channelId, @RequestParam String username) {

    ChannelAuthorization authorization =
        getChannelAuthorizationUseCase.execute(
            new GetChannelAuthorizationCommand(channelId, username));

    List<String> permissions =
        authorization.permissions().stream().map(Permission::code).sorted().toList();

    return ResponseEntity.ok(
        new InternalChannelAuthorizationResponse(
            authorization.channelId(),
            authorization.serverId(),
            authorization.type(),
            permissions,
            authorization.blockedWords()));
  }
}
