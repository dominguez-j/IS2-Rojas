package com.discordia.server.adapter.in.web.controller;

import com.discordia.server.adapter.in.web.dto.server.AdminServerInvestigationResponse;
import com.discordia.server.adapter.in.web.dto.server.AdminServerPageResponse;
import com.discordia.server.adapter.in.web.dto.server.AdminUserInvestigationResponse;
import com.discordia.server.adapter.in.web.mapper.AdminServerResponseMapper;
import com.discordia.server.adapter.in.web.openapi.BearerOperation;
import com.discordia.server.adapter.in.web.openapi.ProblemResponse;
import com.discordia.server.adapter.in.web.openapi.UnauthorizedResponse;
import com.discordia.server.application.service.AdminServerService;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.security.Principal;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/admin/servers")
@RequiredArgsConstructor
@Validated
@Tag(name = "Admin Servers", description = "Listado de servidores para el backoffice")
public class AdminServerController {
  private final AdminServerService adminServerService;
  private final AdminServerResponseMapper responseMapper;

  @GetMapping
  @BearerOperation(
      summary = "Listar servidores (backoffice)",
      description = "Devuelve una página de servidores para el backoffice. Requiere rol STAFF.")
  @ApiResponse(
      responseCode = "200",
      description = "Listado de servidores",
      content =
          @Content(
              mediaType = "application/json",
              schema = @Schema(implementation = AdminServerPageResponse.class)))
  @UnauthorizedResponse
  @ApiResponse(
      responseCode = "403",
      description = "El usuario no tiene rol STAFF",
      content = @Content)
  @ProblemResponse(code = "422", description = "Los parámetros de consulta son inválidos")
  public ResponseEntity<AdminServerPageResponse> search(
      @RequestParam(required = false) @Size(max = 100) @Pattern(regexp = "^[^\\p{Cntrl}]*$")
          String query,
      @RequestParam(defaultValue = "0") @Min(0) @Max(1000000) int page,
      @RequestParam(defaultValue = "20") @Min(1) @Max(100) int size) {
    return ResponseEntity.ok(
        responseMapper.toPageResponse(adminServerService.search(query, page, size)));
  }

  @GetMapping("/{serverId}/investigation")
  @BearerOperation(
      summary = "Consultar el expediente de un servidor",
      description =
          "Devuelve datos, canales, reportes y acciones registradas para el servidor. Requiere rol STAFF.")
  @ApiResponse(
      responseCode = "200",
      description = "Expediente encontrado",
      content =
          @Content(
              mediaType = "application/json",
              schema = @Schema(implementation = AdminServerInvestigationResponse.class)))
  @UnauthorizedResponse
  @ApiResponse(
      responseCode = "403",
      description = "El usuario no tiene rol STAFF",
      content = @Content)
  @ProblemResponse(code = "404", description = "El servidor no existe")
  public ResponseEntity<AdminServerInvestigationResponse> investigateServer(
      @PathVariable UUID serverId) {
    return ResponseEntity.ok(
        responseMapper.toResponse(adminServerService.investigateServer(serverId)));
  }

  @GetMapping("/investigations/users/{username}")
  @BearerOperation(
      summary = "Consultar el contexto de servidor de un usuario",
      description =
          "Devuelve membresías, reportes recibidos y acciones registradas. Requiere rol STAFF.")
  @ApiResponse(
      responseCode = "200",
      description = "Contexto encontrado",
      content =
          @Content(
              mediaType = "application/json",
              schema = @Schema(implementation = AdminUserInvestigationResponse.class)))
  @UnauthorizedResponse
  @ApiResponse(
      responseCode = "403",
      description = "El usuario no tiene rol STAFF",
      content = @Content)
  @ProblemResponse(code = "422", description = "El username es inválido")
  public ResponseEntity<AdminUserInvestigationResponse> investigateUser(
      @PathVariable String username) {
    return ResponseEntity.ok(
        responseMapper.toResponse(adminServerService.investigateUser(username)));
  }

  @DeleteMapping("/{serverId}")
  @BearerOperation(
      summary = "Eliminar un servidor desde el backoffice",
      description =
          "Inicia la baja del servidor: queda inaccesible al instante y su cleanup se "
              + "completa de forma asíncrona. Requiere rol STAFF.")
  @ApiResponse(responseCode = "204", description = "Servidor dado de baja")
  @UnauthorizedResponse
  @ApiResponse(
      responseCode = "403",
      description = "El usuario no tiene rol STAFF",
      content = @Content)
  @ProblemResponse(code = "404", description = "El servidor no existe")
  @ProblemResponse(code = "422", description = "El identificador del servidor es inválido")
  public ResponseEntity<Void> delete(@PathVariable UUID serverId, Principal principal) {
    adminServerService.delete(serverId, principal.getName());
    return ResponseEntity.noContent().build();
  }
}
