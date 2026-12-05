package com.discordia.server.application.usecase.report;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.discordia.server.application.command.report.ListServerReportsCommand;
import com.discordia.server.application.port.out.ServerReportRepositoryPort;
import com.discordia.server.application.usecase.authorization.ServerPermissionVerifier;
import com.discordia.server.domain.exception.server.ServerAccessDeniedException;
import com.discordia.server.domain.model.Permission;
import com.discordia.server.domain.model.ReportStatus;
import com.discordia.server.domain.model.ReportTargetType;
import com.discordia.server.domain.model.ServerReport;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class ListServerReportsServiceTest {

  private ServerReportRepositoryPort reports;
  private ServerPermissionVerifier permissionVerifier;
  private ListServerReportsService service;

  private static final UUID SERVER_ID = UUID.fromString("00000000-0000-0000-0000-000000000900");
  private static final String MODERATOR = "ana";
  private static final Instant NOW = Instant.parse("2026-10-06T12:00:00Z");

  @BeforeEach
  void setUp() {
    reports = mock(ServerReportRepositoryPort.class);
    permissionVerifier = mock(ServerPermissionVerifier.class);
    service = new ListServerReportsService(reports, permissionVerifier);
  }

  @Test
  void shouldRequireManageReportsAndReturnPendingReports() {
    ServerReport report =
        ServerReport.create(SERVER_ID, "mateo", ReportTargetType.MESSAGE, "m1", "Spam", null, NOW);
    when(reports.findByServerIdAndStatusOrderByCreatedAtDesc(SERVER_ID, ReportStatus.PENDING))
        .thenReturn(List.of(report));

    assertThat(
            service.execute(
                new ListServerReportsCommand(SERVER_ID, ReportStatus.PENDING), MODERATOR))
        .containsExactly(report);
    verify(permissionVerifier).require(SERVER_ID, MODERATOR, Permission.MANAGE_REPORTS);
  }

  @Test
  void shouldListAllReportsWhenTheStatusFilterIsNull() {
    ServerReport report =
        ServerReport.create(SERVER_ID, "mateo", ReportTargetType.USER, "lucia", "x", null, NOW);
    when(reports.findByServerIdOrderByCreatedAtDesc(SERVER_ID)).thenReturn(List.of(report));

    assertThat(service.execute(new ListServerReportsCommand(SERVER_ID, null), MODERATOR))
        .containsExactly(report);
  }

  @Test
  void shouldNotQueryWithoutPermission() {
    when(permissionVerifier.require(SERVER_ID, MODERATOR, Permission.MANAGE_REPORTS))
        .thenThrow(new ServerAccessDeniedException("manage_reports"));

    assertThatThrownBy(
            () -> service.execute(new ListServerReportsCommand(SERVER_ID, null), MODERATOR))
        .isInstanceOf(ServerAccessDeniedException.class);

    verify(reports, never()).findByServerIdOrderByCreatedAtDesc(SERVER_ID);
  }
}
