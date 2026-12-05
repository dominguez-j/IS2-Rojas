package com.discordia.server.application.usecase.report;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.discordia.server.application.command.report.ResolveReportCommand;
import com.discordia.server.application.port.out.ModerationAuditLoggerPort;
import com.discordia.server.application.port.out.ServerReportRepositoryPort;
import com.discordia.server.application.usecase.authorization.ServerPermissionVerifier;
import com.discordia.server.domain.exception.report.ReportNotFoundException;
import com.discordia.server.domain.model.ModerationAction;
import com.discordia.server.domain.model.ModerationAuditEntry;
import com.discordia.server.domain.model.Permission;
import com.discordia.server.domain.model.ReportStatus;
import com.discordia.server.domain.model.ReportTargetType;
import com.discordia.server.domain.model.ServerReport;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

class ResolveReportServiceTest {

  private ServerReportRepositoryPort reports;
  private ServerPermissionVerifier permissionVerifier;
  private ModerationAuditLoggerPort audit;
  private ResolveReportService service;

  private static final UUID SERVER_ID = UUID.fromString("00000000-0000-0000-0000-000000000a00");
  private static final String MODERATOR = "ana";
  private static final Long REPORT_ID = 7L;
  private static final Instant NOW = Instant.parse("2026-10-06T12:00:00Z");

  @BeforeEach
  void setUp() {
    reports = mock(ServerReportRepositoryPort.class);
    permissionVerifier = mock(ServerPermissionVerifier.class);
    audit = mock(ModerationAuditLoggerPort.class);
    service =
        new ResolveReportService(
            reports, permissionVerifier, audit, Clock.fixed(NOW, ZoneOffset.UTC));
  }

  @Test
  void shouldResolveAReport() {
    ServerReport pending =
        new ServerReport(
            REPORT_ID,
            SERVER_ID,
            "mateo",
            ReportTargetType.MESSAGE,
            "m1",
            null,
            "Spam",
            null,
            ReportStatus.PENDING,
            NOW,
            null,
            null,
            null,
            null);
    ServerReport resolved = pending.withStatus(ReportStatus.RESOLVED);
    when(reports.findByIdAndServerId(REPORT_ID, SERVER_ID)).thenReturn(Optional.of(pending));
    when(reports.save(resolved)).thenReturn(resolved);

    assertThat(
            service.execute(
                new ResolveReportCommand(SERVER_ID, REPORT_ID, ReportStatus.RESOLVED), MODERATOR))
        .isEqualTo(resolved);
    verify(permissionVerifier).require(SERVER_ID, MODERATOR, Permission.MANAGE_REPORTS);

    ArgumentCaptor<ModerationAuditEntry> auditCaptor =
        ArgumentCaptor.forClass(ModerationAuditEntry.class);
    verify(audit).log(auditCaptor.capture());
    ModerationAuditEntry entry = auditCaptor.getValue();
    assertThat(entry.serverId()).isEqualTo(SERVER_ID);
    assertThat(entry.actor()).isEqualTo(MODERATOR);
    assertThat(entry.action()).isEqualTo(ModerationAction.REPORT_RESOLVED);
    assertThat(entry.reportId()).isEqualTo(REPORT_ID);
    assertThat(entry.reportStatus()).isEqualTo("resolved");
    assertThat(entry.createdAt()).isEqualTo(NOW);
  }

  @Test
  void shouldThrowNotFoundWhenTheReportDoesNotExist() {
    when(reports.findByIdAndServerId(REPORT_ID, SERVER_ID)).thenReturn(Optional.empty());

    assertThatThrownBy(
            () ->
                service.execute(
                    new ResolveReportCommand(SERVER_ID, REPORT_ID, ReportStatus.RESOLVED),
                    MODERATOR))
        .isInstanceOf(ReportNotFoundException.class);
  }
}
