package com.discordia.server.adapter.in.web.controller;

import com.discordia.server.adapter.in.web.dto.server.CreateServerRequest;
import com.discordia.server.adapter.in.web.dto.server.ServerDetailResponse;
import com.discordia.server.adapter.in.web.dto.server.ServerResponse;
import com.discordia.server.adapter.in.web.dto.server.UpdateServerRequest;
import com.discordia.server.adapter.in.web.mapper.ServerResponseMapper;
import com.discordia.server.adapter.in.web.openapi.BearerOperation;
import com.discordia.server.adapter.in.web.openapi.ProblemResponse;
import com.discordia.server.adapter.in.web.openapi.UnauthorizedResponse;
import com.discordia.server.application.result.server.ServerWithPermissions;
import com.discordia.server.application.service.ServerApplicationService;
import com.discordia.server.domain.model.Server;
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
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/servers/")
@RequiredArgsConstructor
@Tag(name = "Servers", description = "Administración de servidores")
public class ServerController {

  private final ServerApplicationService serverService;
  private final ServerResponseMapper serverMapper;

  @PostMapping
  @BearerOperation(
      summary = "Crear un servidor",
      description = "Crea un servidor y asigna como propietario al usuario autenticado.")
  @ApiResponse(
      responseCode = "201",
      description = "Servidor creado",
      content =
          @Content(
              mediaType = "application/json",
              schema = @Schema(implementation = ServerResponse.class)))
  @UnauthorizedResponse
  @ProblemResponse(code = "409", description = "Ya existe un servidor con ese nombre")
  @ProblemResponse(code = "422", description = "El request contiene datos inválidos")
  public ResponseEntity<ServerResponse> createServer(
      @Valid @RequestBody CreateServerRequest request, Principal principal) {
    String ownerUsername = principal.getName();
    Server created =
        serverService.createServer(request.name(), request.description(), ownerUsername);
    return ResponseEntity.status(HttpStatus.CREATED).body(serverMapper.toResponse(created));
  }

  @GetMapping("/{serverId}")
  @BearerOperation(
      summary = "Obtener un servidor por id",
      description =
          "Devuelve el servidor indicado junto a los permisos efectivos del usuario autenticado "
              + "sobre él (vacíos para un no miembro), para que el cliente sepa qué secciones de "
              + "configuración puede usar.")
  @ApiResponse(
      responseCode = "200",
      description = "Servidor encontrado",
      content =
          @Content(
              mediaType = "application/json",
              schema = @Schema(implementation = ServerDetailResponse.class)))
  @UnauthorizedResponse
  @ProblemResponse(code = "403", description = "El usuario no tiene acceso al servidor")
  @ProblemResponse(code = "404", description = "No existe un servidor con ese id")
  @ProblemResponse(code = "422", description = "El id tiene un formato inválido")
  public ResponseEntity<ServerDetailResponse> getServer(
      @PathVariable UUID serverId, Principal principal) {
    ServerWithPermissions result = serverService.getServerDetail(serverId, principal.getName());
    return ResponseEntity.ok(
        serverMapper.toDetailResponse(result.server(), result.viewerPermissions().granted()));
  }

  @GetMapping
  @BearerOperation(
      summary = "Listar mis servidores",
      description = "Devuelve los servidores a los que pertenece el usuario autenticado.")
  @ApiResponse(
      responseCode = "200",
      description = "Listado de servidores del usuario",
      content =
          @Content(
              mediaType = "application/json",
              array = @ArraySchema(schema = @Schema(implementation = ServerResponse.class))))
  @UnauthorizedResponse
  public ResponseEntity<List<ServerResponse>> listServers(Principal principal) {
    String username = principal.getName();
    List<ServerResponse> servers =
        serverService.listServersByUser(username).stream().map(serverMapper::toResponse).toList();
    return ResponseEntity.ok(servers);
  }

  @PatchMapping("/{serverId}")
  @BearerOperation(
      summary = "Actualizar un servidor",
      description = "Actualiza parcialmente el servidor. Solo el propietario puede modificarlo.")
  @ApiResponse(
      responseCode = "200",
      description = "Servidor actualizado",
      content =
          @Content(
              mediaType = "application/json",
              schema = @Schema(implementation = ServerResponse.class)))
  @UnauthorizedResponse
  @ProblemResponse(code = "403", description = "Solo el propietario puede actualizar el servidor")
  @ProblemResponse(code = "404", description = "No existe un servidor con ese id")
  @ProblemResponse(code = "422", description = "El request contiene datos inválidos")
  public ResponseEntity<ServerResponse> updateServer(
      @PathVariable UUID serverId,
      @Valid @RequestBody UpdateServerRequest request,
      Principal principal) {
    String requesterUsername = principal.getName();
    Server updated =
        serverService.updateServer(
            serverId,
            request.name(),
            request.description(),
            request.defaultRoleId(),
            requesterUsername);
    return ResponseEntity.ok(serverMapper.toResponse(updated));
  }

  @DeleteMapping("/{serverId}")
  @BearerOperation(
      summary = "Eliminar un servidor",
      description = "Elimina el servidor. Solo el propietario puede eliminarlo.")
  @ApiResponse(responseCode = "204", description = "Servidor eliminado")
  @UnauthorizedResponse
  @ProblemResponse(code = "403", description = "Solo el propietario puede eliminar el servidor")
  @ProblemResponse(code = "404", description = "No existe un servidor con ese id")
  @ProblemResponse(code = "422", description = "El id tiene un formato inválido")
  public ResponseEntity<Void> deleteServer(@PathVariable UUID serverId, Principal principal) {
    String requesterUsername = principal.getName();
    serverService.deleteServer(serverId, requesterUsername);
    return ResponseEntity.noContent().build();
  }
}
