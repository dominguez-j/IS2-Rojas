package com.discordia.server.adapter.in.web.controller;

import com.discordia.server.adapter.in.web.dto.moderation.ModerationAuditEntryResponse;
import com.discordia.server.adapter.in.web.mapper.ModerationAuditEntryResponseMapper;
import com.discordia.server.adapter.in.web.openapi.BearerOperation;
import com.discordia.server.adapter.in.web.openapi.ProblemResponse;
import com.discordia.server.adapter.in.web.openapi.UnauthorizedResponse;
import com.discordia.server.application.service.ModerationAuditApplicationService;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.ArraySchema;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Positive;
import java.security.Principal;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@Validated
@RequestMapping("/api/v1/servers")
@RequiredArgsConstructor
@Tag(name = "Moderation Audit Log", description = "Registro de auditoría de moderación")
public class ServerAuditLogController {

  private final ModerationAuditApplicationService auditService;
  private final ModerationAuditEntryResponseMapper auditMapper;

  @GetMapping("/{serverId}/audit-log")
  @BearerOperation(
      summary = "Listar el registro de auditoría de moderación",
      description =
          "Devuelve las acciones de moderación registradas en Loki para el servidor, de más"
              + " reciente a más vieja, paginadas por cursor: para la página siguiente se pasa en"
              + " before el entryId de la última entrada recibida. Si la página trae menos de"
              + " limit entradas no hay más. Requiere el permiso view_audit_log o ser propietario"
              + " del servidor.")
  @ApiResponse(
      responseCode = "200",
      description = "Registro de auditoría del servidor",
      content =
          @Content(
              mediaType = "application/json",
              array =
                  @ArraySchema(
                      schema = @Schema(implementation = ModerationAuditEntryResponse.class))))
  @UnauthorizedResponse
  @ProblemResponse(code = "403", description = "No tiene el permiso view_audit_log")
  @ProblemResponse(code = "404", description = "No existe el servidor")
  @ProblemResponse(
      code = "422",
      description = "El id, before o limit tienen un formato o valor inválido")
  @ProblemResponse(code = "503", description = "El registro de auditoría no está disponible")
  public ResponseEntity<List<ModerationAuditEntryResponse>> listAuditLog(
      @PathVariable UUID serverId,
      @Parameter(description = "Cursor: entryId de la última entrada de la página anterior")
          @RequestParam(required = false)
          @Positive
          Long before,
      @Parameter(description = "Cantidad máxima de entradas (1 a 500)")
          @RequestParam(defaultValue = "100")
          @Min(1)
          @Max(500)
          int limit,
      Principal principal) {
    return ResponseEntity.ok(
        auditService.list(serverId, before, limit, principal.getName()).stream()
            .map(auditMapper::toResponse)
            .toList());
  }
}
