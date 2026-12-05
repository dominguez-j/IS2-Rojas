package com.discordia.server.domain.model;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.discordia.server.domain.exception.InvalidUsernameException;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class ServerReportTest {

  private static final UUID SERVER_ID = UUID.fromString("00000000-0000-0000-0000-000000000001");
  private static final Instant NOW = Instant.parse("2026-10-06T12:00:00Z");

  @Test
  void shouldCreateAPendingReport() {
    ServerReport report =
        ServerReport.create(
            SERVER_ID, " Mateo ", ReportTargetType.MESSAGE, "msg_01", " Spam ", " ana: spam ", NOW);

    assertThat(report.reportId()).isNull();
    assertThat(report.reporter()).isEqualTo("mateo");
    assertThat(report.targetType()).isEqualTo(ReportTargetType.MESSAGE);
    assertThat(report.targetRef()).isEqualTo("msg_01");
    assertThat(report.reason()).isEqualTo("Spam");
    assertThat(report.context()).isEqualTo("ana: spam");
    assertThat(report.status()).isEqualTo(ReportStatus.PENDING);
    assertThat(report.createdAt()).isEqualTo(NOW);
  }

  @Test
  void shouldNormalizeAUserTargetToItsUsername() {
    ServerReport report =
        ServerReport.create(
            SERVER_ID, "mateo", ReportTargetType.USER, " Lucia ", "Spam", null, NOW);

    assertThat(report.targetRef()).isEqualTo("lucia");
    assertThat(report.context()).isNull();
  }

  @Test
  void shouldLeaveContextNullWhenBlank() {
    ServerReport report =
        ServerReport.create(SERVER_ID, "mateo", ReportTargetType.MESSAGE, "m1", "Spam", "  ", NOW);

    assertThat(report.context()).isNull();
  }

  @Test
  void shouldReplaceTheStatus() {
    ServerReport report =
        ServerReport.create(SERVER_ID, "mateo", ReportTargetType.MESSAGE, "m1", "Spam", null, NOW);

    assertThat(report.withStatus(ReportStatus.RESOLVED).status()).isEqualTo(ReportStatus.RESOLVED);
    assertThat(report.status()).isEqualTo(ReportStatus.PENDING);
  }

  @Test
  void shouldRejectAnEmptyReason() {
    assertThatThrownBy(
            () ->
                ServerReport.create(
                    SERVER_ID, "mateo", ReportTargetType.MESSAGE, "m1", " ", null, NOW))
        .isInstanceOf(IllegalArgumentException.class);
  }

  @Test
  void shouldRejectAUserTargetThatIsNotAValidUsername() {
    assertThatThrownBy(
            () ->
                ServerReport.create(
                    SERVER_ID, "mateo", ReportTargetType.USER, "x", "Spam", null, NOW))
        .isInstanceOf(InvalidUsernameException.class);
  }

  @Test
  void shouldRoundTripTheTargetTypeCode() {
    for (ReportTargetType type : ReportTargetType.values()) {
      assertThat(ReportTargetType.fromCode(type.code())).isEqualTo(type);
    }
  }

  @Test
  void shouldRoundTripTheStatusCode() {
    for (ReportStatus status : ReportStatus.values()) {
      assertThat(ReportStatus.fromCode(status.code())).isEqualTo(status);
    }
  }
}
