package com.discordia.server.adapter.out.persistence.report;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.discordia.server.domain.model.ReportStatus;
import com.discordia.server.domain.model.ReportTargetType;
import com.discordia.server.domain.model.ServerReport;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class ServerReportRepositoryAdapterTest {

  @Mock private ServerReportRepository repository;

  @Mock private ServerReportMapper mapper;

  @InjectMocks private ServerReportRepositoryAdapter adapter;

  private static final UUID SERVER_ID = UUID.fromString("00000000-0000-0000-0000-000000000001");
  private static final String REPORTER = "mateo";
  private static final Instant NOW = Instant.parse("2026-10-06T12:00:00Z");

  @Test
  void shouldCheckAPendingReportByReporterAndTarget() {
    when(repository.existsByServerIdAndReporterAndTargetTypeAndTargetRefAndStatus(
            SERVER_ID, REPORTER, "message", "m1", "pending"))
        .thenReturn(true);

    assertThat(
            adapter.existsPendingByServerIdAndReporterAndTarget(
                SERVER_ID, REPORTER, ReportTargetType.MESSAGE, "m1"))
        .isTrue();
  }

  @Test
  void shouldListAllReportsOfAServer() {
    ServerReport domain =
        ServerReport.create(SERVER_ID, REPORTER, ReportTargetType.MESSAGE, "m1", "Spam", null, NOW);
    ServerReportEntity entity = entity();
    when(repository.findByServerIdOrderByCreatedAtDescReportIdDesc(SERVER_ID))
        .thenReturn(List.of(entity));
    when(mapper.toDomain(entity)).thenReturn(domain);

    assertThat(adapter.findByServerIdOrderByCreatedAtDesc(SERVER_ID)).containsExactly(domain);
  }

  @Test
  void shouldListReportsByStatus() {
    ServerReport domain =
        ServerReport.create(SERVER_ID, REPORTER, ReportTargetType.MESSAGE, "m1", "Spam", null, NOW);
    ServerReportEntity entity = entity();
    when(repository.findByServerIdAndStatusOrderByCreatedAtDescReportIdDesc(SERVER_ID, "pending"))
        .thenReturn(List.of(entity));
    when(mapper.toDomain(entity)).thenReturn(domain);

    assertThat(adapter.findByServerIdAndStatusOrderByCreatedAtDesc(SERVER_ID, ReportStatus.PENDING))
        .containsExactly(domain);
  }

  @Test
  void shouldFindAReportByIdAndServer() {
    ServerReport domain =
        ServerReport.create(SERVER_ID, REPORTER, ReportTargetType.MESSAGE, "m1", "Spam", null, NOW);
    ServerReportEntity entity = entity();
    when(repository.findByReportIdAndServerId(7L, SERVER_ID)).thenReturn(Optional.of(entity));
    when(mapper.toDomain(entity)).thenReturn(domain);

    assertThat(adapter.findByIdAndServerId(7L, SERVER_ID)).contains(domain);
    verify(repository).findByReportIdAndServerId(7L, SERVER_ID);
  }

  private ServerReportEntity entity() {
    return new ServerReportEntity(
        7L, SERVER_ID, REPORTER, "message", "m1", null, "Spam", null, "pending", NOW, null, null,
        null, null);
  }
}
