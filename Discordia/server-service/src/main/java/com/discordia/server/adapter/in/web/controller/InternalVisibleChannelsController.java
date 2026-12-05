package com.discordia.server.adapter.in.web.controller;

import com.discordia.server.adapter.in.web.dto.channel.InternalVisibleChannelResponse;
import com.discordia.server.adapter.in.web.openapi.InternalServiceOperation;
import com.discordia.server.adapter.in.web.openapi.ProblemResponse;
import com.discordia.server.application.command.channel.ListVisibleChannelsCommand;
import com.discordia.server.application.port.in.channel.ListVisibleChannelsUseCase;
import io.swagger.v3.oas.annotations.media.ArraySchema;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequiredArgsConstructor
@Tag(
    name = "Internal Channel Authorization",
    description = "Autorización de canales consumida internamente por Messaging.")
public class InternalVisibleChannelsController {

  private final ListVisibleChannelsUseCase listVisibleChannelsUseCase;

  @GetMapping("/internal/servers/users/{username}/channels")
  @InternalServiceOperation(
      summary = "Listar los canales de texto que ve un usuario",
      description =
          "Devuelve los canales de texto de todos los servidores del usuario sobre los que tiene "
              + "view_channels, aplicando los overrides por canal. Requiere la credencial "
              + "interna compartida con Messaging.")
  @ApiResponse(
      responseCode = "200",
      description = "Canales visibles; vacío si el usuario no pertenece a ningún servidor",
      content =
          @Content(
              mediaType = "application/json",
              array =
                  @ArraySchema(
                      schema = @Schema(implementation = InternalVisibleChannelResponse.class))))
  @ApiResponse(
      responseCode = "401",
      description = "Credencial interna inválida",
      content = @Content)
  @ProblemResponse(code = "422", description = "El username tiene un formato inválido")
  public ResponseEntity<List<InternalVisibleChannelResponse>> listVisibleChannels(
      @PathVariable String username) {
    return ResponseEntity.ok(
        listVisibleChannelsUseCase.execute(new ListVisibleChannelsCommand(username)).stream()
            .map(
                channel ->
                    new InternalVisibleChannelResponse(channel.channelId(), channel.serverId()))
            .toList());
  }
}
