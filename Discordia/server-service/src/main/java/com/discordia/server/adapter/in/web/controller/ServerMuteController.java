package com.discordia.server.adapter.in.web.controller;

import com.discordia.server.adapter.in.web.dto.member.MuteMemberRequest;
import com.discordia.server.adapter.in.web.dto.member.ServerMuteResponse;
import com.discordia.server.adapter.in.web.mapper.ServerMuteResponseMapper;
import com.discordia.server.adapter.in.web.openapi.BearerOperation;
import com.discordia.server.adapter.in.web.openapi.ProblemResponse;
import com.discordia.server.adapter.in.web.openapi.UnauthorizedResponse;
import com.discordia.server.application.service.ServerMuteApplicationService;
import io.swagger.v3.oas.annotations.media.ArraySchema;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.security.Principal;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/servers")
@RequiredArgsConstructor
@Tag(
    name = "Member Mutes",
    description = "Silenciar temporalmente a un miembro para impedirle enviar mensajes")
public class ServerMuteController {

  private final ServerMuteApplicationService muteService;
  private final ServerMuteResponseMapper muteMapper;

  @GetMapping("/{serverId}/mutes")
  @BearerOperation(
      summary = "Listar los silencios del servidor",
      description =
          "Devuelve los silencios vigentes del servidor, del más reciente al más antiguo. Requiere"
              + " el permiso mute_members o ser propietario del servidor.")
  @ApiResponse(
      responseCode = "200",
      description = "Silencios vigentes del servidor",
      content =
          @Content(
              mediaType = "application/json",
              array = @ArraySchema(schema = @Schema(implementation = ServerMuteResponse.class))))
  @UnauthorizedResponse
  @ProblemResponse(code = "403", description = "No tiene el permiso mute_members")
  @ProblemResponse(code = "404", description = "No existe el servidor")
  @ProblemResponse(code = "422", description = "El id tiene un formato inválido")
  public ResponseEntity<List<ServerMuteResponse>> listMutes(
      @PathVariable UUID serverId, Principal principal) {
    List<ServerMuteResponse> mutes =
        muteService.listMutedMembers(serverId, principal.getName()).stream()
            .map(muteMapper::toResponse)
            .toList();
    return ResponseEntity.ok(mutes);
  }

  @PostMapping("/{serverId}/mutes")
  @BearerOperation(
      summary = "Silenciar a un usuario",
      description =
          "Silencia temporalmente a un miembro: le impide enviar mensajes hasta que la duración"
              + " venza. Requiere el permiso mute_members o ser propietario del servidor.")
  @ApiResponse(responseCode = "200", description = "Usuario silenciado")
  @UnauthorizedResponse
  @ProblemResponse(code = "403", description = "No tiene el permiso mute_members")
  @ProblemResponse(code = "404", description = "No existe el servidor o el usuario no es miembro")
  @ProblemResponse(code = "409", description = "El objetivo es el propietario")
  @ProblemResponse(code = "422", description = "El request no es válido")
  public ResponseEntity<ServerMuteResponse> muteMember(
      @PathVariable UUID serverId,
      @Valid @RequestBody MuteMemberRequest request,
      Principal principal) {
    ServerMuteResponse mute =
        muteMapper.toResponse(
            muteService.muteMember(
                serverId,
                request.username(),
                request.durationSeconds(),
                request.reason(),
                null,
                principal.getName()));
    return ResponseEntity.ok(mute);
  }

  @DeleteMapping("/{serverId}/mutes/{username}")
  @BearerOperation(
      summary = "Levantar un silencio",
      description =
          "Elimina el silencio y permite volver a enviar mensajes de inmediato. Requiere el permiso"
              + " mute_members o ser propietario del servidor.")
  @ApiResponse(responseCode = "204", description = "Silencio levantado")
  @UnauthorizedResponse
  @ProblemResponse(code = "403", description = "No tiene el permiso mute_members")
  @ProblemResponse(
      code = "404",
      description = "No existe el servidor o el usuario no está silenciado")
  @ProblemResponse(code = "422", description = "Algún valor tiene un formato inválido")
  public ResponseEntity<Void> unmuteMember(
      @PathVariable UUID serverId, @PathVariable String username, Principal principal) {
    muteService.unmuteMember(serverId, username, principal.getName());
    return ResponseEntity.noContent().build();
  }
}
