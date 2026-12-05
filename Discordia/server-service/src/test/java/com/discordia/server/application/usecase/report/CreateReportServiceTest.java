package com.discordia.server.application.usecase.report;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.discordia.server.application.command.report.CreateReportCommand;
import com.discordia.server.application.port.out.ModerationAuditLoggerPort;
import com.discordia.server.application.port.out.ServerMemberRepositoryPort;
import com.discordia.server.application.port.out.ServerReportRepositoryPort;
import com.discordia.server.application.port.out.ServerRepositoryPort;
import com.discordia.server.domain.exception.member.MemberNotFoundException;
import com.discordia.server.domain.exception.report.ReportAlreadyPendingException;
import com.discordia.server.domain.exception.server.ServerAccessDeniedException;
import com.discordia.server.domain.exception.server.ServerNotFoundException;
import com.discordia.server.domain.model.ModerationAction;
import com.discordia.server.domain.model.ModerationAuditEntry;
import com.discordia.server.domain.model.ReportStatus;
import com.discordia.server.domain.model.ReportTargetType;
import com.discordia.server.domain.model.Server;
import com.discordia.server.domain.model.ServerReport;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

class CreateReportServiceTest {

  private ServerRepositoryPort servers;
  private ServerMemberRepositoryPort members;
  private ServerReportRepositoryPort reports;
  private ModerationAuditLoggerPort audit;
  private CreateReportService service;

  private static final UUID SERVER_ID = UUID.fromString("00000000-0000-0000-0000-000000000800");
  private static final UUID CHANNEL_ID = UUID.fromString("00000000-0000-0000-0000-000000000801");
  private static final String REPORTER = "mateo";
  private static final String TARGET = "lucia";
  private static final Instant NOW = Instant.parse("2026-10-06T12:00:00Z");

  @BeforeEach
  void setUp() {
    servers = mock(ServerRepositoryPort.class);
    members = mock(ServerMemberRepositoryPort.class);
    reports = mock(ServerReportRepositoryPort.class);
    audit = mock(ModerationAuditLoggerPort.class);
    Clock clock = Clock.fixed(NOW, ZoneOffset.UTC);
    service = new CreateReportService(servers, members, reports, audit, clock);
    when(servers.findById(SERVER_ID)).thenReturn(Optional.of(server()));
    when(members.existsByServerIdAndUsername(SERVER_ID, REPORTER)).thenReturn(true);
  }

  @Test
  void shouldCreateAMessageReportForAMember() {
    ServerReport saved =
        ServerReport.create(
            SERVER_ID, REPORTER, ReportTargetType.MESSAGE, "msg_01", "Spam", "lucia: spam", NOW);
    when(reports.save(any(ServerReport.class))).thenReturn(saved);

    ServerReport result =
        service.execute(
            new CreateReportCommand(
                SERVER_ID, ReportTargetType.MESSAGE, "msg_01", CHANNEL_ID, "Spam", "lucia: spam"),
            REPORTER);

    assertThat(result).isEqualTo(saved);
    verify(reports)
        .save(
            argThat(
                report ->
                    report.reporter().equals(REPORTER)
                        && report.targetType() == ReportTargetType.MESSAGE
                        && report.status() == ReportStatus.PENDING));

    ArgumentCaptor<ModerationAuditEntry> auditCaptor =
        ArgumentCaptor.forClass(ModerationAuditEntry.class);
    verify(audit).log(auditCaptor.capture());
    ModerationAuditEntry entry = auditCaptor.getValue();
    assertThat(entry.serverId()).isEqualTo(SERVER_ID);
    assertThat(entry.actor()).isEqualTo(REPORTER);
    assertThat(entry.action()).isEqualTo(ModerationAction.REPORT_CREATED);
    assertThat(entry.reportId()).isEqualTo(saved.reportId());
    assertThat(entry.target()).isEqualTo("msg_01");
    assertThat(entry.createdAt()).isEqualTo(NOW);
  }

  @Test
  void shouldCreateAUserReportWhenTheTargetIsAMember() {
    when(members.existsByServerIdAndUsername(SERVER_ID, TARGET)).thenReturn(true);
    ServerReport saved =
        ServerReport.create(SERVER_ID, REPORTER, ReportTargetType.USER, TARGET, "Toxic", null, NOW);
    when(reports.save(any(ServerReport.class))).thenReturn(saved);

    ServerReport result =
        service.execute(
            new CreateReportCommand(SERVER_ID, ReportTargetType.USER, TARGET, "Toxic", null),
            REPORTER);

    assertThat(result.targetRef()).isEqualTo(TARGET);
  }

  @Test
  void shouldRejectReportingOneself() {
    assertThatThrownBy(
            () ->
                service.execute(
                    new CreateReportCommand(SERVER_ID, ReportTargetType.USER, REPORTER, "x", null),
                    REPORTER))
        .isInstanceOf(ServerAccessDeniedException.class);

    verify(reports, never()).save(any());
  }

  @Test
  void shouldRejectAUserTargetThatIsNotAMember() {
    when(members.existsByServerIdAndUsername(SERVER_ID, TARGET)).thenReturn(false);

    assertThatThrownBy(
            () ->
                service.execute(
                    new CreateReportCommand(SERVER_ID, ReportTargetType.USER, TARGET, "x", null),
                    REPORTER))
        .isInstanceOf(MemberNotFoundException.class);
  }

  @Test
  void shouldRejectADuplicatePendingReport() {
    when(reports.existsPendingByServerIdAndReporterAndTarget(
            SERVER_ID, REPORTER, ReportTargetType.MESSAGE, "msg_01"))
        .thenReturn(true);

    assertThatThrownBy(
            () ->
                service.execute(
                    new CreateReportCommand(
                        SERVER_ID, ReportTargetType.MESSAGE, "msg_01", CHANNEL_ID, "Spam", null),
                    REPORTER))
        .isInstanceOf(ReportAlreadyPendingException.class);
  }

  @Test
  void shouldRejectANonMember() {
    when(members.existsByServerIdAndUsername(SERVER_ID, REPORTER)).thenReturn(false);

    assertThatThrownBy(
            () ->
                service.execute(
                    new CreateReportCommand(
                        SERVER_ID, ReportTargetType.MESSAGE, "msg_01", "Spam", null),
                    REPORTER))
        .isInstanceOf(ServerAccessDeniedException.class);
  }

  @Test
  void shouldThrowNotFoundWhenTheServerDoesNotExist() {
    when(servers.findById(SERVER_ID)).thenReturn(Optional.empty());

    assertThatThrownBy(
            () ->
                service.execute(
                    new CreateReportCommand(
                        SERVER_ID, ReportTargetType.MESSAGE, "msg_01", "Spam", null),
                    REPORTER))
        .isInstanceOf(ServerNotFoundException.class);
  }

  private Server server() {
    Instant now = Instant.now();
    return new Server(
        SERVER_ID, "Dev", null, "mateo", null, now, "mateo", now, "mateo", null, null);
  }
}
