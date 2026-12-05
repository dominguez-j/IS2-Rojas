package com.discordia.server.adapter.out.persistence.server;

import com.discordia.server.adapter.out.persistence.channel.ChannelRepository;
import com.discordia.server.adapter.out.persistence.member.ServerMemberRepository;
import com.discordia.server.adapter.out.persistence.report.ServerReportEntity;
import com.discordia.server.adapter.out.persistence.report.ServerReportRepository;
import com.discordia.server.application.port.out.AdminServerQueryPort;
import com.discordia.server.application.result.AdminInvestigationReport;
import com.discordia.server.application.result.AdminServerInvestigation;
import com.discordia.server.application.result.AdminServerPage;
import com.discordia.server.application.result.AdminServerSummary;
import com.discordia.server.application.result.AdminUserInvestigation;
import com.discordia.server.application.result.AdminUserServerMembership;
import com.discordia.server.domain.exception.server.ServerNotFoundException;
import com.discordia.server.domain.model.Username;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Component;

@Component
public class AdminServerQueryAdapter implements AdminServerQueryPort {
  private final ServerRepository repository;
  private final ServerMemberRepository members;
  private final ChannelRepository channels;
  private final ServerReportRepository reports;

  public AdminServerQueryAdapter(
      ServerRepository repository,
      ServerMemberRepository members,
      ChannelRepository channels,
      ServerReportRepository reports) {
    this.repository = repository;
    this.members = members;
    this.channels = channels;
    this.reports = reports;
  }

  @Override
  public AdminServerPage search(String query, int page, int size) {
    String normalizedQuery = query == null || query.isBlank() ? "" : query.strip();
    var result =
        repository.searchForAdministration(
            normalizedQuery, PageRequest.of(page, size, Sort.by(Sort.Direction.ASC, "name")));
    return new AdminServerPage(
        result.getContent().stream()
            .map(
                server ->
                    new AdminServerSummary(
                        server.getServerId(),
                        server.getName(),
                        server.getOwnerUsername(),
                        server.getMemberCount(),
                        server.getCreatedAt()))
            .toList(),
        result.getNumber(),
        result.getSize(),
        result.getTotalElements(),
        result.getTotalPages());
  }

  @Override
  public AdminUserInvestigation investigateUser(String username) {
    String normalized = new Username(username).value();
    var memberships =
        members.findByIdUsername(normalized).stream()
            .flatMap(
                member ->
                    repository
                        .findByServerIdAndDeletedAtIsNull(member.getId().getServerId())
                        .map(
                            server ->
                                new AdminUserServerMembership(
                                    server.getServerId(),
                                    server.getName(),
                                    server.getOwnerUsername(),
                                    member.getJoinedAt()))
                        .stream())
            .sorted((left, right) -> right.joinedAt().compareTo(left.joinedAt()))
            .toList();
    var reportEntities =
        reports
            .findTop50ByTargetTypeAndTargetRefOrderByCreatedAtDescReportIdDesc("user", normalized)
            .stream()
            .toList();
    var serverNames = serverNames(reportEntities);
    var userReports = reportEntities.stream().map(report -> toReport(report, serverNames)).toList();
    return new AdminUserInvestigation(normalized, memberships, userReports);
  }

  @Override
  public AdminServerInvestigation investigateServer(UUID serverId) {
    var server =
        repository
            .findByServerIdAndDeletedAtIsNull(serverId)
            .orElseThrow(() -> new ServerNotFoundException("Server not found with id " + serverId));
    var serverMembers = members.findByIdServerId(serverId);
    var channelIds =
        channels.findByServerIdAndDeletedAtIsNull(serverId).stream()
            .map(channel -> channel.getChannelId())
            .toList();
    var serverReports =
        reports.findTop50ByServerIdOrderByCreatedAtDescReportIdDesc(serverId).stream()
            .map(report -> toReport(report, Map.of(serverId, server.getName())))
            .toList();
    return new AdminServerInvestigation(
        serverId,
        server.getName(),
        server.getDescription(),
        server.getOwnerUsername(),
        serverMembers.size(),
        server.getCreatedAt(),
        channelIds,
        serverReports);
  }

  private Map<UUID, String> serverNames(List<ServerReportEntity> reportEntities) {
    var ids = reportEntities.stream().map(ServerReportEntity::getServerId).distinct().toList();
    if (ids.isEmpty()) {
      return Map.of();
    }
    return repository.findByServerIdInAndDeletedAtIsNull(ids).stream()
        .collect(Collectors.toMap(ServerEntity::getServerId, ServerEntity::getName));
  }

  private AdminInvestigationReport toReport(
      ServerReportEntity report, Map<UUID, String> serverNames) {
    String serverName = serverNames.getOrDefault(report.getServerId(), "Servidor eliminado");
    return new AdminInvestigationReport(
        report.getReportId(),
        report.getServerId(),
        serverName,
        report.getReporter(),
        report.getTargetType(),
        report.getTargetRef(),
        report.getReason(),
        report.getContext(),
        report.getStatus(),
        report.getCreatedAt(),
        report.getResolvedBy(),
        report.getResolvedAt(),
        report.getActionTaken(),
        report.getActionDetails());
  }
}
