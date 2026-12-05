package com.discordia.server.adapter.out.persistence.report;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

@Repository
public interface ServerReportRepository extends JpaRepository<ServerReportEntity, Long> {
  boolean existsByServerIdAndReporterAndTargetTypeAndTargetRefAndStatus(
      UUID serverId, String reporter, String targetType, String targetRef, String status);

  List<ServerReportEntity> findByServerIdOrderByCreatedAtDescReportIdDesc(UUID serverId);

  List<ServerReportEntity> findByServerIdAndStatusOrderByCreatedAtDescReportIdDesc(
      UUID serverId, String status);

  Optional<ServerReportEntity> findByReportIdAndServerId(Long reportId, UUID serverId);

  List<ServerReportEntity> findByServerIdAndTargetTypeAndTargetRef(
      UUID serverId, String targetType, String targetRef);

  List<ServerReportEntity> findByServerId(UUID serverId);

  List<ServerReportEntity> findByServerIdAndStatus(UUID serverId, String status);

  List<ServerReportEntity> findTop50ByTargetTypeAndTargetRefOrderByCreatedAtDescReportIdDesc(
      String targetType, String targetRef);

  List<ServerReportEntity> findTop50ByServerIdOrderByCreatedAtDescReportIdDesc(UUID serverId);
}
