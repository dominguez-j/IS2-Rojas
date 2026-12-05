package com.discordia.server.adapter.in.web.controller;

import com.discordia.server.adapter.in.web.dto.role.CreateRoleRequest;
import com.discordia.server.adapter.in.web.dto.role.RoleResponse;
import com.discordia.server.adapter.in.web.dto.role.UpdateRoleRequest;
import com.discordia.server.adapter.in.web.mapper.RoleResponseMapper;
import com.discordia.server.adapter.in.web.openapi.BearerOperation;
import com.discordia.server.adapter.in.web.openapi.ProblemResponse;
import com.discordia.server.adapter.in.web.openapi.UnauthorizedResponse;
import com.discordia.server.application.result.role.RoleWithPermissions;
import com.discordia.server.application.service.RoleApplicationService;
import com.discordia.server.domain.model.Permission;
import io.swagger.v3.oas.annotations.media.ArraySchema;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.security.Principal;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/servers/{serverId}/roles")
@RequiredArgsConstructor
@Tag(name = "Roles", description = "Roles locales de un servidor y su asignación a miembros")
public class RoleController {

  private final RoleApplicationService roleService;
  private final RoleResponseMapper roleMapper;

  @GetMapping
  @BearerOperation(
      summary = "Listar roles de un servidor",
      description =
          "Devuelve los roles vigentes del servidor indicado, ordenados por posición, cada uno con "
              + "los códigos de sus permisos vigentes.")
  @ApiResponse(
      responseCode = "200",
      description = "Listado de roles",
      content =
          @Content(
              mediaType = "application/json",
              array = @ArraySchema(schema = @Schema(implementation = RoleResponse.class))))
  @UnauthorizedResponse
  @ProblemResponse(code = "404", description = "No existe un servidor con ese id")
  @ProblemResponse(code = "422", description = "El id tiene un formato inválido")
  public ResponseEntity<List<RoleResponse>> getRolesByServer(@PathVariable UUID serverId) {
    List<RoleResponse> roles =
        roleService.getRolesByServer(serverId).stream().map(roleMapper::toResponse).toList();
    return ResponseEntity.ok(roles);
  }

  @PostMapping
  @BearerOperation(
      summary = "Crear un rol",
      description =
          "Crea un rol dentro de un servidor con los permisos indicados. Solo el propietario puede "
              + "hacerlo.")
  @ApiResponse(
      responseCode = "201",
      description = "Rol creado",
      content =
          @Content(
              mediaType = "application/json",
              schema = @Schema(implementation = RoleResponse.class)))
  @UnauthorizedResponse
  @ProblemResponse(code = "403", description = "Solo el propietario puede administrar los roles")
  @ProblemResponse(code = "404", description = "No existe un servidor con ese id")
  @ProblemResponse(code = "409", description = "Ya existe un rol con ese nombre en el servidor")
  @ProblemResponse(code = "422", description = "El request contiene datos inválidos")
  public ResponseEntity<RoleResponse> createRole(
      @PathVariable UUID serverId,
      @Valid @RequestBody CreateRoleRequest request,
      Principal principal) {
    RoleWithPermissions role =
        roleService.createRole(
            serverId,
            request.name(),
            request.color(),
            toPermissions(request.permissions()),
            principal.getName());
    return ResponseEntity.status(HttpStatus.CREATED).body(roleMapper.toResponse(role));
  }

  @PatchMapping("/{roleId}")
  @BearerOperation(
      summary = "Actualizar un rol",
      description =
          "Renombra, recolorea, reordena y/o reemplaza el conjunto de permisos del rol. Requiere "
              + "manage_roles y que el rol no esté por encima del propio; al reordenar, el rol no "
              + "puede quedar a la par ni por encima del rol más alto del actor (el propio solo "
              + "puede bajar). El propietario no tiene restricciones. El rol @everyone es "
              + "inmutable: nombre, color, posición y permisos quedan fijos y cualquier intento "
              + "responde 409.")
  @ApiResponse(
      responseCode = "200",
      description = "Rol actualizado",
      content =
          @Content(
              mediaType = "application/json",
              schema = @Schema(implementation = RoleResponse.class)))
  @UnauthorizedResponse
  @ProblemResponse(
      code = "403",
      description =
          "Falta manage_roles, el rol o la posición pedida no están por debajo del propio, o se"
              + " toca administrator sin serlo")
  @ProblemResponse(code = "404", description = "No existe un rol con ese id")
  @ProblemResponse(
      code = "409",
      description = "Ya existe un rol con ese nombre o es el rol @everyone")
  @ProblemResponse(code = "422", description = "El request contiene datos inválidos")
  public ResponseEntity<RoleResponse> updateRole(
      @PathVariable UUID serverId,
      @PathVariable Long roleId,
      @Valid @RequestBody UpdateRoleRequest request,
      Principal principal) {
    RoleWithPermissions updated =
        roleService.updateRole(
            roleId,
            request.name(),
            request.color(),
            request.position(),
            toPermissions(request.permissions()),
            principal.getName());
    return ResponseEntity.ok(roleMapper.toResponse(updated));
  }

  @DeleteMapping("/{roleId}")
  @BearerOperation(
      summary = "Eliminar un rol",
      description =
          "Elimina el rol y deja sin efecto sus asignaciones. Solo el propietario puede eliminarlo.")
  @ApiResponse(responseCode = "204", description = "Rol eliminado")
  @UnauthorizedResponse
  @ProblemResponse(code = "403", description = "Solo el propietario puede administrar los roles")
  @ProblemResponse(code = "404", description = "No existe un rol con ese id")
  @ProblemResponse(code = "409", description = "No se puede eliminar el rol @everyone")
  @ProblemResponse(code = "422", description = "El id tiene un formato inválido")
  public ResponseEntity<Void> deleteRole(
      @PathVariable UUID serverId, @PathVariable Long roleId, Principal principal) {
    roleService.deleteRole(roleId, principal.getName());
    return ResponseEntity.noContent().build();
  }

  /**
   * Traduce los códigos del request al catálogo del dominio. Un código desconocido falla acá;
   * además el {@code @Pattern} del DTO lo rechaza con 422 antes de llegar a este punto.
   */
  private static Set<Permission> toPermissions(List<String> codes) {
    if (codes == null) {
      return null;
    }
    Set<Permission> permissions = EnumSet.noneOf(Permission.class);
    codes.forEach(code -> permissions.add(Permission.fromCode(code)));
    return permissions;
  }
}
