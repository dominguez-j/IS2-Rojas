package com.discordia.server.adapter.out.persistence.report;

import com.discordia.server.application.port.out.ServerReportRepositoryPort;
import com.discordia.server.domain.model.ReportStatus;
import com.discordia.server.domain.model.ReportTargetType;
import com.discordia.server.domain.model.ServerReport;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Component;

@Component
public class ServerReportRepositoryAdapter implements ServerReportRepositoryPort {

  private final ServerReportRepository repository;
  private final ServerReportMapper mapper;

  public ServerReportRepositoryAdapter(
      ServerReportRepository repository, ServerReportMapper mapper) {
    this.repository = repository;
    this.mapper = mapper;
  }

  @Override
  public ServerReport save(ServerReport report) {
    return mapper.toDomain(repository.save(mapper.toEntity(report)));
  }

  @Override
  public boolean existsPendingByServerIdAndReporterAndTarget(
      UUID serverId, String reporter, ReportTargetType targetType, String targetRef) {
    return repository.existsByServerIdAndReporterAndTargetTypeAndTargetRefAndStatus(
        serverId, reporter, targetType.code(), targetRef, ReportStatus.PENDING.code());
  }

  @Override
  public List<ServerReport> findByServerIdOrderByCreatedAtDesc(UUID serverId) {
    return repository.findByServerIdOrderByCreatedAtDescReportIdDesc(serverId).stream()
        .map(mapper::toDomain)
        .toList();
  }

  @Override
  public List<ServerReport> findByServerIdAndStatusOrderByCreatedAtDesc(
      UUID serverId, ReportStatus status) {
    return repository
        .findByServerIdAndStatusOrderByCreatedAtDescReportIdDesc(serverId, status.code())
        .stream()
        .map(mapper::toDomain)
        .toList();
  }

  @Override
  public Optional<ServerReport> findByIdAndServerId(Long reportId, UUID serverId) {
    return repository.findByReportIdAndServerId(reportId, serverId).map(mapper::toDomain);
  }

  @Override
  public List<ServerReport> findByServerIdAndTarget(
      UUID serverId, ReportTargetType targetType, String targetRef) {
    return repository
        .findByServerIdAndTargetTypeAndTargetRef(serverId, targetType.code(), targetRef)
        .stream()
        .map(mapper::toDomain)
        .toList();
  }

  @Override
  public List<ServerReport> findByServerId(UUID serverId, ReportStatus status) {
    if (status == null) {
      return repository.findByServerId(serverId).stream().map(mapper::toDomain).toList();
    }
    return repository.findByServerIdAndStatus(serverId, status.code()).stream()
        .map(mapper::toDomain)
        .toList();
  }
}
