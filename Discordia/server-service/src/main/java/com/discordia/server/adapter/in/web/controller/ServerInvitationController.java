package com.discordia.server.adapter.in.web.controller;

import com.discordia.server.adapter.in.web.dto.invitation.ActiveServerInvitationResponse;
import com.discordia.server.adapter.in.web.dto.invitation.CreateServerInvitationRequest;
import com.discordia.server.adapter.in.web.dto.invitation.ServerInvitationResponse;
import com.discordia.server.adapter.in.web.dto.member.ServerMemberResponse;
import com.discordia.server.adapter.in.web.mapper.ServerInvitationResponseMapper;
import com.discordia.server.adapter.in.web.mapper.ServerMemberResponseMapper;
import com.discordia.server.adapter.in.web.openapi.BearerOperation;
import com.discordia.server.adapter.in.web.openapi.ProblemResponse;
import com.discordia.server.adapter.in.web.openapi.UnauthorizedResponse;
import com.discordia.server.application.command.invitation.GenerateServerInvitationCommand;
import com.discordia.server.application.command.invitation.ListActiveServerInvitationsCommand;
import com.discordia.server.application.command.invitation.RevokeServerInvitationCommand;
import com.discordia.server.application.command.member.JoinServerByInvitationCommand;
import com.discordia.server.application.port.in.invitation.GenerateServerInvitationUseCase;
import com.discordia.server.application.port.in.invitation.ListActiveServerInvitationsUseCase;
import com.discordia.server.application.port.in.invitation.RevokeServerInvitationUseCase;
import com.discordia.server.application.port.in.member.JoinServerByInvitationUseCase;
import com.discordia.server.application.result.invitation.GeneratedServerInvitation;
import com.discordia.server.application.result.member.JoinedServerMember;
import io.swagger.v3.oas.annotations.Parameter;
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
import org.springframework.http.HttpStatus;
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
@Tag(name = "Invitations", description = "Crear invitaciones a servidores y unirse con ellas")
public class ServerInvitationController {
  private final GenerateServerInvitationUseCase generateInvitation;
  private final ListActiveServerInvitationsUseCase listInvitations;
  private final RevokeServerInvitationUseCase revokeInvitation;
  private final JoinServerByInvitationUseCase joinServer;
  private final ServerInvitationResponseMapper invitationMapper;
  private final ServerMemberResponseMapper memberMapper;

  @PostMapping("/{serverId}/invitations")
  @BearerOperation(
      summary = "Crear una invitación a un servidor",
      description =
          "Genera un token de invitación. Solo se guarda su hash, así que el token se devuelve"
              + " una única vez. Cualquier miembro del servidor puede crearla.")
  @ApiResponse(
      responseCode = "201",
      description = "Invitación creada",
      content =
          @Content(
              mediaType = "application/json",
              schema = @Schema(implementation = ServerInvitationResponse.class)))
  @UnauthorizedResponse
  @ProblemResponse(code = "403", description = "El usuario no es miembro del servidor")
  @ProblemResponse(code = "404", description = "No existe un servidor con ese id")
  @ProblemResponse(code = "422", description = "El id o el request contienen datos inválidos")
  public ResponseEntity<ServerInvitationResponse> createInvitation(
      @PathVariable UUID serverId,
      @Valid @RequestBody(required = false) CreateServerInvitationRequest request,
      Principal principal) {
    Long maxAgeSeconds = request == null ? null : request.maxAgeSeconds();
    Integer maxUses = request == null ? null : request.maxUses();
    GeneratedServerInvitation generated =
        generateInvitation.execute(
            new GenerateServerInvitationCommand(
                serverId, principal.getName(), maxAgeSeconds, maxUses));
    return ResponseEntity.status(HttpStatus.CREATED).body(invitationMapper.toResponse(generated));
  }

  @GetMapping("/{serverId}/invitations")
  @BearerOperation(
      summary = "Listar invitaciones activas de un servidor",
      description =
          "Devuelve las invitaciones que todavía pueden usarse, sin exponer tokens ni hashes.")
  @ApiResponse(
      responseCode = "200",
      description = "Invitaciones activas",
      content =
          @Content(
              mediaType = "application/json",
              array =
                  @ArraySchema(
                      schema = @Schema(implementation = ActiveServerInvitationResponse.class))))
  @UnauthorizedResponse
  @ProblemResponse(code = "403", description = "El usuario no es miembro del servidor")
  @ProblemResponse(code = "404", description = "No existe un servidor con ese id")
  @ProblemResponse(code = "422", description = "El id tiene un formato inválido")
  public ResponseEntity<List<ActiveServerInvitationResponse>> listActiveInvitations(
      @PathVariable UUID serverId, Principal principal) {
    List<ActiveServerInvitationResponse> response =
        listInvitations
            .execute(new ListActiveServerInvitationsCommand(serverId, principal.getName()))
            .stream()
            .map(invitationMapper::toActiveResponse)
            .toList();
    return ResponseEntity.ok(response);
  }

  @DeleteMapping("/{serverId}/invitations/{invitationId}")
  @BearerOperation(
      summary = "Revocar una invitación",
      description = "Revoca inmediatamente una invitación del servidor.")
  @ApiResponse(responseCode = "204", description = "Invitación revocada")
  @UnauthorizedResponse
  @ProblemResponse(code = "403", description = "El usuario no es miembro del servidor")
  @ProblemResponse(code = "404", description = "La invitación no existe en el servidor")
  @ProblemResponse(code = "422", description = "Alguno de los ids tiene un formato inválido")
  public ResponseEntity<Void> revokeInvitation(
      @PathVariable UUID serverId, @PathVariable UUID invitationId, Principal principal) {
    revokeInvitation.execute(
        new RevokeServerInvitationCommand(serverId, invitationId, principal.getName()));
    return ResponseEntity.noContent().build();
  }

  @PostMapping("/invitations/{token}/join")
  @BearerOperation(
      summary = "Unirse a un servidor con una invitación",
      description = "Consume el token de invitación y agrega al usuario autenticado como miembro.")
  @ApiResponse(
      responseCode = "200",
      description = "El usuario se unió al servidor",
      content =
          @Content(
              mediaType = "application/json",
              schema = @Schema(implementation = ServerMemberResponse.class)))
  @UnauthorizedResponse
  @ProblemResponse(code = "404", description = "La invitación no existe, expiró o ya fue usada")
  @ProblemResponse(code = "422", description = "El token tiene un formato inválido")
  public ResponseEntity<ServerMemberResponse> join(
      @Parameter(description = "Token de la invitación", example = "abc123") @PathVariable
          String token,
      Principal principal) {
    String username = principal.getName();
    JoinedServerMember joined =
        joinServer.execute(new JoinServerByInvitationCommand(token, username));
    return ResponseEntity.ok(memberMapper.toResponse(joined.member(), joined.roles()));
  }
}
