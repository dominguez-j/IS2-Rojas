package com.discordia.server.adapter.in.web.controller;

import com.discordia.server.adapter.in.web.dto.member.ServerMemberResponse;
import com.discordia.server.adapter.in.web.dto.role.MemberRoleResponse;
import com.discordia.server.adapter.in.web.mapper.RoleResponseMapper;
import com.discordia.server.adapter.in.web.mapper.ServerMemberResponseMapper;
import com.discordia.server.adapter.in.web.openapi.BearerOperation;
import com.discordia.server.adapter.in.web.openapi.ProblemResponse;
import com.discordia.server.adapter.in.web.openapi.UnauthorizedResponse;
import com.discordia.server.application.port.out.MemberRoleRepositoryPort;
import com.discordia.server.application.port.out.RoleRepositoryPort;
import com.discordia.server.application.service.RoleApplicationService;
import com.discordia.server.application.service.ServerMemberApplicationService;
import io.swagger.v3.oas.annotations.media.ArraySchema;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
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
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/servers/")
@RequiredArgsConstructor
@Tag(name = "Server Members", description = "Membresías de usuarios en servidores")
public class ServerMemberController {

  private final ServerMemberApplicationService serverMemberService;
  private final RoleApplicationService roleService;
  private final ServerMemberResponseMapper serverMemberMapper;
  private final RoleResponseMapper roleMapper;
  private final MemberRoleRepositoryPort memberRoleRepositoryPort;
  private final RoleRepositoryPort roleRepositoryPort;

  @GetMapping("/{serverId}/members")
  @BearerOperation(
      summary = "Listar miembros de un servidor",
      description =
          "Devuelve las membresías del servidor indicado. Si se envía roleId, solo devuelve los"
              + " miembros que tienen ese rol asignado.")
  @ApiResponse(
      responseCode = "200",
      description = "Listado de miembros",
      content =
          @Content(
              mediaType = "application/json",
              array = @ArraySchema(schema = @Schema(implementation = ServerMemberResponse.class))))
  @UnauthorizedResponse
  @ProblemResponse(code = "404", description = "No existe un servidor o un rol con ese id")
  @ProblemResponse(code = "422", description = "Algún id tiene un formato inválido")
  public ResponseEntity<List<ServerMemberResponse>> listMembers(
      @PathVariable UUID serverId, @RequestParam(name = "roleId", required = false) Long roleId) {
    List<ServerMemberResponse> members =
        serverMemberService.listMembers(serverId, roleId).stream()
            .map(
                member -> {
                  // Obtener roles del miembro
                  List<String> memberRoles = new java.util.ArrayList<>();
                  try {
                    var assignments =
                        memberRoleRepositoryPort.findByServerIdAndMemberUsernameAndDeletedAtIsNull(
                            serverId, member.username());
                    for (var assignment : assignments) {
                      var roleOpt = roleRepositoryPort.findById(assignment.roleId());
                      roleOpt.ifPresent(role -> memberRoles.add(role.name()));
                    }
                  } catch (Exception e) {
                    // Si falla, continuar sin roles
                  }
                  return serverMemberMapper.toResponse(member, memberRoles);
                })
            .toList();
    return ResponseEntity.ok(members);
  }

  // Ruta literal: Spring la prioriza sobre /members/{username}, y "me" no es un username válido
  // (el mínimo son 3 caracteres), así que no choca con la expulsión.
  @DeleteMapping("/{serverId}/members/me")
  @BearerOperation(
      summary = "Abandonar un servidor",
      description =
          "Elimina la membresía del usuario autenticado y sus roles en el servidor. El propietario"
              + " no puede salir: antes debe transferir la propiedad o eliminar el servidor.")
  @ApiResponse(responseCode = "204", description = "El usuario abandonó el servidor")
  @UnauthorizedResponse
  @ProblemResponse(code = "404", description = "No existe el servidor o el usuario no es miembro")
  @ProblemResponse(code = "409", description = "El propietario no puede abandonar el servidor")
  @ProblemResponse(code = "422", description = "El id tiene un formato inválido")
  public ResponseEntity<Void> leaveServer(@PathVariable UUID serverId, Principal principal) {
    serverMemberService.leaveServer(serverId, principal.getName());
    return ResponseEntity.noContent().build();
  }

  @DeleteMapping("/{serverId}/members/{username}")
  @BearerOperation(
      summary = "Expulsar a un miembro",
      description =
          "Elimina la membresía del usuario indicado, sin impedirle volver a entrar. Requiere el"
              + " permiso kick_members o ser propietario del servidor. El propietario no puede ser"
              + " expulsado; para bloquear el ingreso está POST /servers/{serverId}/bans.")
  @ApiResponse(responseCode = "204", description = "Miembro expulsado")
  @UnauthorizedResponse
  @ProblemResponse(code = "403", description = "No tiene el permiso kick_members")
  @ProblemResponse(code = "404", description = "No existe el servidor o el usuario no es miembro")
  @ProblemResponse(code = "409", description = "El propietario no puede ser expulsado")
  @ProblemResponse(code = "422", description = "Algún valor tiene un formato inválido")
  public ResponseEntity<Void> kickMember(
      @PathVariable UUID serverId,
      @PathVariable String username,
      @RequestParam(required = false) String reason,
      Principal principal) {
    serverMemberService.kickMember(serverId, username, reason, null, principal.getName());
    return ResponseEntity.noContent().build();
  }

  @PostMapping("/{serverId}/members/{username}/roles/{roleId}")
  @BearerOperation(
      summary = "Asignar un rol a un miembro",
      description =
          "Asigna el rol al miembro indicado. El rol debe pertenecer al servidor de la ruta."
              + " Requiere manage_roles y que el rol esté por debajo del rol más alto del actor;"
              + " un rol con administrator solo lo asigna el propietario o un administrador.")
  @ApiResponse(
      responseCode = "201",
      description = "Rol asignado",
      content =
          @Content(
              mediaType = "application/json",
              schema = @Schema(implementation = MemberRoleResponse.class)))
  @UnauthorizedResponse
  @ProblemResponse(
      code = "403",
      description =
          "Falta manage_roles, el rol no está por debajo del propio o tiene administrator y el"
              + " actor no es administrador")
  @ProblemResponse(code = "404", description = "No existe el servidor, el rol o el miembro")
  @ProblemResponse(
      code = "409",
      description = "El rol @everyone no se asigna a mano, o el miembro ya lo tiene")
  @ProblemResponse(code = "422", description = "Algún valor tiene un formato inválido")
  public ResponseEntity<MemberRoleResponse> assignRoleToMember(
      @PathVariable UUID serverId,
      @PathVariable String username,
      @PathVariable Long roleId,
      Principal principal) {
    MemberRoleResponse response =
        roleMapper.toResponse(
            roleService.assignRoleToMember(serverId, username, roleId, principal.getName()));
    return ResponseEntity.status(HttpStatus.CREATED).body(response);
  }

  @DeleteMapping("/{serverId}/members/{username}/roles/{roleId}")
  @BearerOperation(
      summary = "Quitar un rol de un miembro",
      description =
          "Quita el rol al miembro indicado. Requiere manage_roles y que el rol esté por debajo"
              + " del rol más alto del actor; un rol con administrator solo lo quita el"
              + " propietario o un administrador.")
  @ApiResponse(responseCode = "204", description = "Rol quitado")
  @UnauthorizedResponse
  @ProblemResponse(
      code = "403",
      description =
          "Falta manage_roles, el rol no está por debajo del propio o tiene administrator y el"
              + " actor no es administrador")
  @ProblemResponse(code = "404", description = "No existe el rol, o no está asignado al miembro")
  @ProblemResponse(code = "409", description = "El rol @everyone no se puede quitar de un miembro")
  @ProblemResponse(code = "422", description = "Algún valor tiene un formato inválido")
  public ResponseEntity<Void> removeRoleFromMember(
      @PathVariable UUID serverId,
      @PathVariable String username,
      @PathVariable Long roleId,
      Principal principal) {
    roleService.removeRoleFromMember(serverId, username, roleId, principal.getName());
    return ResponseEntity.noContent().build();
  }
}
