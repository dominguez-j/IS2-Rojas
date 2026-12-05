package com.discordia.server.adapter.in.web.controller;

import com.discordia.server.adapter.in.web.dto.channel.AssignCategoryRequest;
import com.discordia.server.adapter.in.web.dto.channel.ChannelResponse;
import com.discordia.server.adapter.in.web.dto.channel.ChannelRolePermissionsOverrideResponse;
import com.discordia.server.adapter.in.web.dto.channel.CreateChannelRequest;
import com.discordia.server.adapter.in.web.dto.channel.OverrideChannelRolePermissionsRequest;
import com.discordia.server.adapter.in.web.dto.channel.ServerChannelsResponse;
import com.discordia.server.adapter.in.web.dto.channel.UpdateChannelRequest;
import com.discordia.server.adapter.in.web.mapper.ChannelResponseMapper;
import com.discordia.server.adapter.in.web.mapper.ChannelRolePermissionsOverrideResponseMapper;
import com.discordia.server.adapter.in.web.openapi.BearerOperation;
import com.discordia.server.adapter.in.web.openapi.ProblemResponse;
import com.discordia.server.adapter.in.web.openapi.UnauthorizedResponse;
import com.discordia.server.application.command.channel.OverrideChannelRolePermissionsCommand;
import com.discordia.server.application.result.category.ServerChannelLayout;
import com.discordia.server.application.result.channel.ChannelRolePermissionsOverride;
import com.discordia.server.application.service.CategoryApplicationService;
import com.discordia.server.application.service.ChannelApplicationService;
import com.discordia.server.application.service.ChannelRolePermissionApplicationService;
import com.discordia.server.domain.model.Channel;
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
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/servers/")
@RequiredArgsConstructor
@Tag(name = "Channels", description = "Administración de canales de servidor")
public class ChannelController {

  private final ChannelApplicationService channelService;
  private final CategoryApplicationService categoryService;
  private final ChannelRolePermissionApplicationService channelRolePermissionService;
  private final ChannelResponseMapper channelMapper;
  private final ChannelRolePermissionsOverrideResponseMapper channelRolePermissionMapper;

  @PostMapping("/channels")
  @BearerOperation(summary = "Crear un canal", description = "Crea un canal dentro de un servidor.")
  @ApiResponse(
      responseCode = "201",
      description = "Canal creado",
      content =
          @Content(
              mediaType = "application/json",
              schema = @Schema(implementation = ChannelResponse.class)))
  @UnauthorizedResponse
  @ProblemResponse(code = "404", description = "No existe la categoría indicada")
  @ProblemResponse(
      code = "409",
      description = "Ya existe un canal con ese nombre en el mismo ámbito")
  @ProblemResponse(code = "422", description = "El request contiene datos inválidos")
  public ResponseEntity<ChannelResponse> createChannel(
      @Valid @RequestBody CreateChannelRequest request, Principal principal) {

    String requesterUsername = principal.getName();

    Channel channel =
        channelService.createChannel(
            request.serverId(),
            request.categoryId(),
            request.name(),
            request.type(),
            requesterUsername);
    return ResponseEntity.status(HttpStatus.CREATED).body(channelMapper.toResponse(channel));
  }

  @PatchMapping("/channels/{id}")
  @BearerOperation(
      summary = "Actualizar un canal",
      description = "Actualiza parcialmente el nombre, el tema y/o la posición del canal.")
  @ApiResponse(
      responseCode = "200",
      description = "Canal actualizado",
      content =
          @Content(
              mediaType = "application/json",
              schema = @Schema(implementation = ChannelResponse.class)))
  @UnauthorizedResponse
  @ProblemResponse(code = "403", description = "Solo el propietario puede actualizar el canal")
  @ProblemResponse(code = "404", description = "No existe un canal con ese id")
  @ProblemResponse(
      code = "409",
      description = "La actualización conflictúa con el estado actual del recurso")
  @ProblemResponse(code = "422", description = "El request contiene datos inválidos")
  public ResponseEntity<ChannelResponse> updateChannel(
      @PathVariable UUID id,
      @Valid @RequestBody UpdateChannelRequest request,
      Principal principal) {

    String requesterUsername = principal.getName();

    Channel updatedChannel =
        channelService.updateChannel(
            id, request.name(), request.topic(), request.position(), requesterUsername);

    return ResponseEntity.ok(channelMapper.toResponse(updatedChannel));
  }

  @PutMapping("/channels/{id}/category")
  @BearerOperation(
      summary = "Asignar un canal a una categoría",
      description =
          "Mueve el canal a la categoría indicada. Solo el propietario puede organizar canales.")
  @ApiResponse(
      responseCode = "200",
      description = "Canal asignado a la categoría",
      content =
          @Content(
              mediaType = "application/json",
              schema = @Schema(implementation = ChannelResponse.class)))
  @UnauthorizedResponse
  @ProblemResponse(code = "403", description = "Solo el propietario puede organizar canales")
  @ProblemResponse(code = "404", description = "No existe el canal o la categoría indicados")
  @ProblemResponse(
      code = "409",
      description = "Ya existe un canal con ese nombre en la categoría destino")
  @ProblemResponse(
      code = "422",
      description = "La categoría y el canal pertenecen a servidores distintos")
  public ResponseEntity<ChannelResponse> assignChannelToCategory(
      @PathVariable UUID id, @RequestBody AssignCategoryRequest request, Principal principal) {

    Channel channel =
        channelService.assignChannelToCategory(
            id, request.categoryId(), request.position(), principal.getName());

    return ResponseEntity.ok(channelMapper.toResponse(channel));
  }

  @DeleteMapping("/channels/{id}/category")
  @BearerOperation(
      summary = "Quitar un canal de su categoría",
      description =
          "Mueve el canal a la sección general. Solo el propietario puede organizar canales.")
  @ApiResponse(
      responseCode = "200",
      description = "Canal movido a la sección general",
      content =
          @Content(
              mediaType = "application/json",
              schema = @Schema(implementation = ChannelResponse.class)))
  @UnauthorizedResponse
  @ProblemResponse(code = "403", description = "Solo el propietario puede organizar canales")
  @ProblemResponse(code = "404", description = "No existe un canal con ese id")
  @ProblemResponse(
      code = "409",
      description = "Ya existe un canal con ese nombre en la sección general")
  @ProblemResponse(code = "422", description = "El id tiene un formato inválido")
  public ResponseEntity<ChannelResponse> unassignChannelFromCategory(
      @PathVariable UUID id, Principal principal) {

    Channel channel = channelService.assignChannelToCategory(id, null, null, principal.getName());

    return ResponseEntity.ok(channelMapper.toResponse(channel));
  }

  @DeleteMapping("/channels/{id}")
  @BearerOperation(summary = "Eliminar un canal", description = "Elimina el canal indicado.")
  @ApiResponse(responseCode = "204", description = "Canal eliminado")
  @UnauthorizedResponse
  @ProblemResponse(code = "403", description = "El usuario no tiene acceso al canal")
  @ProblemResponse(code = "404", description = "No existe un canal con ese id")
  @ProblemResponse(code = "422", description = "El id tiene un formato inválido")
  public ResponseEntity<Void> deleteChannel(@PathVariable UUID id, Principal principal) {
    String requesterUsername = principal.getName();
    channelService.deleteChannel(id, requesterUsername);
    return ResponseEntity.noContent().build();
  }

  @GetMapping("/{serverId}/channels")
  @BearerOperation(
      summary = "Listar canales de un servidor",
      description =
          "Devuelve los canales del servidor que el usuario autenticado puede ver: los ocultos "
              + "por sus permisos de canal no se incluyen.")
  @ApiResponse(
      responseCode = "200",
      description = "Listado de canales",
      content =
          @Content(
              mediaType = "application/json",
              array = @ArraySchema(schema = @Schema(implementation = ChannelResponse.class))))
  @UnauthorizedResponse
  @ProblemResponse(code = "422", description = "El id tiene un formato inválido")
  public ResponseEntity<List<ChannelResponse>> getChannelsByServer(
      @PathVariable UUID serverId, Principal principal) {
    List<ChannelResponse> channels =
        channelService.getChannelsByServer(serverId, principal.getName()).stream()
            .map(channelMapper::toResponse)
            .toList();
    return ResponseEntity.ok(channels);
  }

  @PatchMapping("/channels/{channelId}/roles/{roleId}/permissions")
  @BearerOperation(
      summary = "Sobrescribir permisos de un rol en un canal",
      description =
          "Define los permisos de un rol para un canal específico sin afectar los permisos "
              + "generales del rol en el resto del servidor. Solo quien tiene manage_roles puede "
              + "hacerlo, y solo sobre un rol que no le quede por encima en la jerarquía y con "
              + "permisos que ya tenga.")
  @ApiResponse(
      responseCode = "200",
      description = "Permisos sobrescritos",
      content =
          @Content(
              mediaType = "application/json",
              schema = @Schema(implementation = ChannelRolePermissionsOverrideResponse.class)))
  @UnauthorizedResponse
  @ProblemResponse(
      code = "403",
      description =
          "No tienes permisos para administrar roles, el rol está por encima del tuyo en la "
              + "jerarquía o querés escribir un permiso que no tenés")
  @ProblemResponse(code = "404", description = "No existe el canal o el rol indicados")
  @ProblemResponse(code = "422", description = "El request contiene datos inválidos")
  public ResponseEntity<ChannelRolePermissionsOverrideResponse> overrideChannelRolePermissions(
      @PathVariable UUID channelId,
      @PathVariable Long roleId,
      @Valid @RequestBody OverrideChannelRolePermissionsRequest request,
      Principal principal) {

    String requesterUsername = principal.getName();

    ChannelRolePermissionsOverride result =
        channelRolePermissionService.overrideChannelRolePermissions(
            new OverrideChannelRolePermissionsCommand(
                channelId, roleId, toPermissions(request.permissions())),
            requesterUsername);

    return ResponseEntity.ok(channelRolePermissionMapper.toResponse(result, channelId, roleId));
  }

  @GetMapping("/channels/{channelId}/roles/{roleId}/permissions")
  @BearerOperation(
      summary = "Consultar permisos de un rol en un canal",
      description =
          "Devuelve los permisos vigentes del rol en ese canal: la sobrescritura si existe; si no, "
              + "los que el rol tiene en el servidor, que es de donde parte la primera edición. "
              + "Solo quien tiene manage_roles puede consultarla.")
  @ApiResponse(
      responseCode = "200",
      description = "Permisos sobrescritos vigentes",
      content =
          @Content(
              mediaType = "application/json",
              schema = @Schema(implementation = ChannelRolePermissionsOverrideResponse.class)))
  @UnauthorizedResponse
  @ProblemResponse(code = "403", description = "No tienes permisos para administrar roles")
  @ProblemResponse(code = "404", description = "No existe el canal o el rol indicados")
  @ProblemResponse(code = "422", description = "El id tiene un formato inválido")
  public ResponseEntity<ChannelRolePermissionsOverrideResponse> getChannelRolePermissions(
      @PathVariable UUID channelId, @PathVariable Long roleId, Principal principal) {
    ChannelRolePermissionsOverride result =
        channelRolePermissionService.overrideChannelRolePermissions(
            new OverrideChannelRolePermissionsCommand(channelId, roleId, null),
            principal.getName());

    return ResponseEntity.ok(channelRolePermissionMapper.toResponse(result, channelId, roleId));
  }

  @GetMapping("/{serverId}/channels/grouped")
  @BearerOperation(
      summary = "Listar canales agrupados por categoría",
      description =
          "Devuelve las categorías ordenadas con sus canales y, por separado, "
              + "los canales sin categoría (sección general). Solo entran los canales que el "
              + "usuario autenticado puede ver.")
  @ApiResponse(
      responseCode = "200",
      description = "Canales agrupados por categoría",
      content =
          @Content(
              mediaType = "application/json",
              schema = @Schema(implementation = ServerChannelsResponse.class)))
  @UnauthorizedResponse
  @ProblemResponse(code = "422", description = "El id tiene un formato inválido")
  public ResponseEntity<ServerChannelsResponse> getGroupedChannels(
      @PathVariable UUID serverId, Principal principal) {
    ServerChannelLayout layout =
        categoryService.getServerChannelLayout(serverId, principal.getName());
    return ResponseEntity.ok(channelMapper.toGroupedResponse(layout));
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
