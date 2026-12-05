package com.discordia.server.application.port.out;

import com.discordia.server.domain.model.ReportStatus;
import com.discordia.server.domain.model.ReportTargetType;
import com.discordia.server.domain.model.ServerReport;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Reportes de moderación de un servidor. */
public interface ServerReportRepositoryPort {

  ServerReport save(ServerReport report);

  /** ¿El reporter ya tiene un reporte pendiente sobre ese mismo contenido? */
  boolean existsPendingByServerIdAndReporterAndTarget(
      UUID serverId, String reporter, ReportTargetType targetType, String targetRef);

  /** Reportes del servidor, del más reciente al más viejo. */
  List<ServerReport> findByServerIdOrderByCreatedAtDesc(UUID serverId);

  List<ServerReport> findByServerIdAndStatusOrderByCreatedAtDesc(
      UUID serverId, ReportStatus status);

  Optional<ServerReport> findByIdAndServerId(Long reportId, UUID serverId);

  List<ServerReport> findByServerIdAndTarget(
      UUID serverId, ReportTargetType targetType, String targetRef);

  /** Todos los reportes del servidor con un status específico (o todos si status es null). */
  List<ServerReport> findByServerId(UUID serverId, ReportStatus status);
}
