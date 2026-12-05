package com.discordia.server.application.usecase.report;

import com.discordia.server.application.command.report.ListServerReportsGroupedCommand;
import com.discordia.server.application.port.in.report.ListServerReportsGroupedUseCase;
import com.discordia.server.application.port.out.ServerReportRepositoryPort;
import com.discordia.server.application.usecase.authorization.ServerPermissionVerifier;
import com.discordia.server.domain.model.Permission;
import com.discordia.server.domain.model.ReportStatus;
import com.discordia.server.domain.model.ReportTargetType;
import com.discordia.server.domain.model.ServerReport;
import com.discordia.server.domain.model.ServerReportGroup;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Lista reportes agrupados por target (usuario o mensaje). Exige {@code manage_reports} (o ser
 * propietario).
 */
@Service
@RequiredArgsConstructor
public class ListServerReportsGroupedService implements ListServerReportsGroupedUseCase {

  private final ServerReportRepositoryPort reports;
  private final ServerPermissionVerifier permissionVerifier;

  private static final int MAX_RECENT_REPORTS = 5;
  private static final int MAX_HISTORICAL_COUNT = 100;

  @Override
  @Transactional(readOnly = true)
  public List<ServerReportGroup> execute(
      ListServerReportsGroupedCommand command, String requesterUsername) {
    // 1. Validar permisos
    permissionVerifier.require(command.serverId(), requesterUsername, Permission.MANAGE_REPORTS);

    // 2. Obtener todos los reportes del servidor con el filtro de status
    List<ServerReport> allReports = reports.findByServerId(command.serverId(), command.status());

    // 3. Agrupar por targetType + targetRef
    Map<String, List<ServerReport>> groups = new LinkedHashMap<>();
    for (ServerReport report : allReports) {
      String key = report.targetType().code() + ":" + report.targetRef();
      groups.computeIfAbsent(key, k -> new ArrayList<>()).add(report);
    }

    // 4. Convertir a ServerReportGroup
    return groups.values().stream()
        .map(
            reportList -> {
              ReportTargetType targetType = reportList.get(0).targetType();
              String targetRef = reportList.get(0).targetRef();

              int pendingCount =
                  (int) reportList.stream().filter(r -> r.status() == ReportStatus.PENDING).count();

              int historicalCount =
                  (int)
                      reportList.stream()
                          .filter(
                              r ->
                                  r.status() == ReportStatus.RESOLVED
                                      || r.status() == ReportStatus.DISMISSED)
                          .count();

              List<ServerReport> recentReports =
                  reportList.stream()
                      .sorted(Comparator.comparing(ServerReport::createdAt).reversed())
                      .limit(MAX_RECENT_REPORTS)
                      .collect(Collectors.toList());

              return new ServerReportGroup(
                  targetType, targetRef, pendingCount, historicalCount, recentReports);
            })
        .sorted(
            Comparator.comparing(
                group ->
                    group.recentReports().isEmpty()
                        ? Instant.MIN
                        : group.recentReports().get(0).createdAt(),
                Comparator.reverseOrder()))
        .collect(Collectors.toList());
  }
}
