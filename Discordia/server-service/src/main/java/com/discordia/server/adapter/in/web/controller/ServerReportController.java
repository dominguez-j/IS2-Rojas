package com.discordia.server.adapter.in.web.controller;

import com.discordia.server.adapter.in.web.dto.report.CreateReportRequest;
import com.discordia.server.adapter.in.web.dto.report.ResolveReportRequest;
import com.discordia.server.adapter.in.web.dto.report.ResolveReportWithActionsRequest;
import com.discordia.server.adapter.in.web.dto.report.ServerReportGroupResponse;
import com.discordia.server.adapter.in.web.dto.report.ServerReportResponse;
import com.discordia.server.adapter.in.web.mapper.ServerReportResponseMapper;
import com.discordia.server.adapter.in.web.openapi.BearerOperation;
import com.discordia.server.adapter.in.web.openapi.ProblemResponse;
import com.discordia.server.adapter.in.web.openapi.UnauthorizedResponse;
import com.discordia.server.application.service.ServerReportApplicationService;
import com.discordia.server.domain.model.ReportStatus;
import com.discordia.server.domain.model.ReportTargetType;
import com.discordia.server.domain.model.ServerReport;
import com.discordia.server.domain.model.ServerReportGroup;
import io.swagger.v3.oas.annotations.media.ArraySchema;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Pattern;
import java.net.URI;
import java.security.Principal;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.support.ServletUriComponentsBuilder;

@RestController
@RequestMapping("/api/v1/servers")
@RequiredArgsConstructor
@Validated
@Tag(
    name = "Server Reports",
    description = "Reportar mensajes o usuarios para la revisión de los moderadores")
public class ServerReportController {

  private final ServerReportApplicationService reportService;
  private final ServerReportResponseMapper reportMapper;

  @PostMapping("/{serverId}/reports")
  @BearerOperation(
      summary = "Reportar un mensaje o un usuario",
      description =
          "Registra un reporte del miembro actual sobre un mensaje o un usuario del servidor. Cualquier"
              + " miembro puede reportar. Si ya tiene un reporte pendiente sobre el mismo contenido,"
              + " devuelve 409.")
  @ApiResponse(
      responseCode = "201",
      description = "Reporte creado",
      content =
          @Content(
              mediaType = "application/json",
              schema = @Schema(implementation = ServerReportResponse.class)))
  @UnauthorizedResponse
  @ProblemResponse(code = "403", description = "No es miembro del servidor o se reporta a sí mismo")
  @ProblemResponse(code = "404", description = "No existe el servidor o el usuario reportado")
  @ProblemResponse(code = "409", description = "Ya tiene un reporte pendiente sobre ese contenido")
  @ProblemResponse(code = "422", description = "El request no es válido")
  public ResponseEntity<ServerReportResponse> createReport(
      @PathVariable UUID serverId,
      @Valid @RequestBody CreateReportRequest request,
      Principal principal) {
    ServerReport created =
        request.channelId() == null
            ? reportService.createReport(
                serverId,
                ReportTargetType.fromCode(request.targetType()),
                request.targetRef(),
                request.reason(),
                request.context(),
                principal.getName())
            : reportService.createReport(
                serverId,
                ReportTargetType.fromCode(request.targetType()),
                request.targetRef(),
                request.channelId(),
                request.reason(),
                request.context(),
                principal.getName());
    ServerReportResponse report = reportMapper.toResponse(created);

    URI location =
        ServletUriComponentsBuilder.fromCurrentRequest()
            .path("/{reportId}")
            .buildAndExpand(report.reportId())
            .toUri();
    return ResponseEntity.created(location).body(report);
  }

  @GetMapping("/{serverId}/reports")
  @BearerOperation(
      summary = "Listar los reportes del servidor",
      description =
          "Devuelve los reportes del servidor, del más reciente al más viejo. Por defecto solo los"
              + " pendientes; `status` acepta pending, resolved, dismissed o all. Requiere el permiso"
              + " manage_reports o ser propietario del servidor.")
  @ApiResponse(
      responseCode = "200",
      description = "Reportes del servidor",
      content =
          @Content(
              mediaType = "application/json",
              array = @ArraySchema(schema = @Schema(implementation = ServerReportResponse.class))))
  @UnauthorizedResponse
  @ProblemResponse(code = "403", description = "No tiene el permiso manage_reports")
  @ProblemResponse(code = "404", description = "No existe el servidor")
  @ProblemResponse(code = "422", description = "El filtro o el id tienen un formato inválido")
  public ResponseEntity<List<ServerReportResponse>> listReports(
      @PathVariable UUID serverId,
      @RequestParam(defaultValue = "pending")
          @Pattern(regexp = "pending|resolved|dismissed|all", message = "Invalid status filter")
          String status,
      Principal principal) {
    ReportStatus filter = "all".equals(status) ? null : ReportStatus.fromCode(status);
    List<ServerReportResponse> reports =
        reportService.listReports(serverId, filter, principal.getName()).stream()
            .map(reportMapper::toResponse)
            .toList();
    return ResponseEntity.ok(reports);
  }

  @GetMapping("/{serverId}/reports/grouped")
  @BearerOperation(
      summary = "Listar reportes agrupados por target",
      description =
          "Devuelve reportes del servidor agrupados por usuario o mensaje reportado, "
              + "mostrando cuántos reportes pendientes e históricos hay para cada target. "
              + "Por defecto solo los pendientes; `status` acepta pending, resolved, dismissed o all. "
              + "Requiere el permiso manage_reports o ser propietario del servidor.")
  @ApiResponse(
      responseCode = "200",
      description = "Reportes agrupados del servidor",
      content =
          @Content(
              mediaType = "application/json",
              array =
                  @ArraySchema(schema = @Schema(implementation = ServerReportGroupResponse.class))))
  @UnauthorizedResponse
  @ProblemResponse(code = "403", description = "No tiene el permiso manage_reports")
  @ProblemResponse(code = "404", description = "No existe el servidor")
  @ProblemResponse(code = "422", description = "El filtro tiene un formato inválido")
  public ResponseEntity<List<ServerReportGroupResponse>> listReportsGrouped(
      @PathVariable UUID serverId,
      @RequestParam(defaultValue = "pending")
          @Pattern(regexp = "pending|resolved|dismissed|all", message = "Invalid status filter")
          String status,
      Principal principal) {
    ReportStatus filter = "all".equals(status) ? null : ReportStatus.fromCode(status);
    List<ServerReportGroupResponse> groups =
        reportService.listReportsGrouped(serverId, filter, principal.getName()).stream()
            .map(this::toGroupResponse)
            .toList();
    return ResponseEntity.ok(groups);
  }

  private ServerReportGroupResponse toGroupResponse(ServerReportGroup group) {
    List<ServerReportResponse> recentReports =
        group.recentReports().stream().map(reportMapper::toResponse).toList();
    return new ServerReportGroupResponse(
        group.targetType().code(),
        group.targetRef(),
        group.pendingCount(),
        group.historicalCount(),
        recentReports);
  }

  @PatchMapping("/{serverId}/reports/{reportId}")
  @BearerOperation(
      summary = "Resolver o descartar un reporte",
      description =
          "Marca un reporte como resuelto o descartado. Requiere el permiso manage_reports o ser"
              + " propietario del servidor.")
  @ApiResponse(
      responseCode = "200",
      description = "Reporte actualizado",
      content =
          @Content(
              mediaType = "application/json",
              schema = @Schema(implementation = ServerReportResponse.class)))
  @UnauthorizedResponse
  @ProblemResponse(code = "403", description = "No tiene el permiso manage_reports")
  @ProblemResponse(code = "404", description = "No existe el servidor o el reporte")
  @ProblemResponse(code = "422", description = "El request no es válido")
  public ResponseEntity<ServerReportResponse> resolveReport(
      @PathVariable UUID serverId,
      @PathVariable Long reportId,
      @Valid @RequestBody ResolveReportRequest request,
      Principal principal) {
    return ResponseEntity.ok(
        reportMapper.toResponse(
            reportService.resolveReport(
                serverId, reportId, ReportStatus.fromCode(request.status()), principal.getName())));
  }

  @PatchMapping("/{serverId}/reports/{reportId}/resolve-with-actions")
  @BearerOperation(
      summary = "Resolver reporte con acciones opcionales",
      description =
          "Marca un reporte como resuelto o descartado y opcionalmente: "
              + "(1) borra el mensaje reportado, (2) silencia al usuario reportado, "
              + "(3) banea al usuario reportado, (4) expulsa al usuario reportado. "
              + "Requiere el permiso manage_reports o ser propietario del servidor.")
  @ApiResponse(
      responseCode = "200",
      description = "Reporte resuelto con acciones aplicadas",
      content =
          @Content(
              mediaType = "application/json",
              schema = @Schema(implementation = ServerReportResponse.class)))
  @UnauthorizedResponse
  @ProblemResponse(code = "403", description = "No tiene el permiso manage_reports")
  @ProblemResponse(code = "404", description = "No existe el servidor o el reporte")
  @ProblemResponse(code = "422", description = "El request no es válido")
  @ProblemResponse(code = "502", description = "Messaging no confirmó el borrado solicitado")
  public ResponseEntity<ServerReportResponse> resolveReportWithActions(
      @PathVariable UUID serverId,
      @PathVariable Long reportId,
      @Valid @RequestBody ResolveReportWithActionsRequest request,
      Principal principal) {
    return ResponseEntity.ok(
        reportMapper.toResponse(
            reportService.resolveReportWithActions(
                serverId,
                reportId,
                request.status(),
                request.deleteMessage(),
                request.channelId(),
                request.messageId(),
                request.targetUsername(),
                request.muteUser(),
                request.muteDurationSeconds(),
                request.muteReason(),
                request.banUser(),
                request.banReason(),
                request.kickUser(),
                request.kickReason(),
                principal.getName())));
  }
}
