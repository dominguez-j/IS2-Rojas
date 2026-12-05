package com.discordia.server.adapter.in.web.controller;

import com.discordia.server.adapter.in.web.dto.member.BanMemberRequest;
import com.discordia.server.adapter.in.web.dto.member.ServerBanResponse;
import com.discordia.server.adapter.in.web.mapper.ServerBanResponseMapper;
import com.discordia.server.adapter.in.web.openapi.BearerOperation;
import com.discordia.server.adapter.in.web.openapi.ProblemResponse;
import com.discordia.server.adapter.in.web.openapi.UnauthorizedResponse;
import com.discordia.server.application.service.ServerBanApplicationService;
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
    name = "Member Bans",
    description = "Bloquear y desbloquear el ingreso de usuarios a un servidor")
public class ServerBanController {

  private final ServerBanApplicationService banService;
  private final ServerBanResponseMapper banMapper;

  @GetMapping("/{serverId}/bans")
  @BearerOperation(
      summary = "Listar los bans del servidor",
      description =
          "Devuelve los bans vigentes del servidor, del más reciente al más antiguo. Requiere el"
              + " permiso ban_members o ser propietario del servidor.")
  @ApiResponse(
      responseCode = "200",
      description = "Bans vigentes del servidor",
      content =
          @Content(
              mediaType = "application/json",
              array = @ArraySchema(schema = @Schema(implementation = ServerBanResponse.class))))
  @UnauthorizedResponse
  @ProblemResponse(code = "403", description = "No tiene el permiso ban_members")
  @ProblemResponse(code = "404", description = "No existe el servidor")
  @ProblemResponse(code = "422", description = "El id tiene un formato inválido")
  public ResponseEntity<List<ServerBanResponse>> listBans(
      @PathVariable UUID serverId, Principal principal) {
    List<ServerBanResponse> bans =
        banService.listBans(serverId, principal.getName()).stream()
            .map(banMapper::toResponse)
            .toList();
    return ResponseEntity.ok(bans);
  }

  @PostMapping("/{serverId}/bans")
  @BearerOperation(
      summary = "Banear a un usuario",
      description =
          "Expulsa al miembro del servidor y deja un ban que le impide volver a entrar por"
              + " invitación hasta que se levante. Requiere el permiso ban_members o ser"
              + " propietario del servidor.")
  @ApiResponse(responseCode = "204", description = "Usuario baneado")
  @UnauthorizedResponse
  @ProblemResponse(code = "403", description = "No tiene el permiso ban_members")
  @ProblemResponse(code = "404", description = "No existe el servidor o el usuario no es miembro")
  @ProblemResponse(
      code = "409",
      description = "El usuario ya está baneado o el objetivo es el propietario")
  @ProblemResponse(code = "422", description = "El request no es válido")
  public ResponseEntity<Void> banMember(
      @PathVariable UUID serverId,
      @Valid @RequestBody BanMemberRequest request,
      Principal principal) {
    banService.banMember(serverId, request.username(), request.reason(), null, principal.getName());
    return ResponseEntity.noContent().build();
  }

  @DeleteMapping("/{serverId}/bans/{username}")
  @BearerOperation(
      summary = "Levantar un ban",
      description =
          "Elimina el ban y permite volver a entrar por invitación. Requiere el permiso"
              + " ban_members o ser propietario del servidor.")
  @ApiResponse(responseCode = "204", description = "Ban levantado")
  @UnauthorizedResponse
  @ProblemResponse(code = "403", description = "No tiene el permiso ban_members")
  @ProblemResponse(code = "404", description = "No existe el servidor o el usuario no está baneado")
  @ProblemResponse(code = "422", description = "Algún valor tiene un formato inválido")
  public ResponseEntity<Void> unbanMember(
      @PathVariable UUID serverId, @PathVariable String username, Principal principal) {
    banService.unbanMember(serverId, username, principal.getName());
    return ResponseEntity.noContent().build();
  }
}
