package com.discordia.server.application.usecase.moderation;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.discordia.server.application.command.moderation.GetAuditLogCommand;
import com.discordia.server.application.port.out.ModerationAuditQueryPort;
import com.discordia.server.application.usecase.authorization.ServerPermissionVerifier;
import com.discordia.server.domain.model.ModerationAction;
import com.discordia.server.domain.model.ModerationAuditEntry;
import com.discordia.server.domain.model.Permission;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class GetAuditLogServiceTest {

  private static final UUID SERVER_ID = UUID.fromString("00000000-0000-0000-0000-000000000500");
  private static final String REQUESTER = "mateo";

  private ModerationAuditQueryPort audit;
  private ServerPermissionVerifier permissionVerifier;
  private GetAuditLogService service;

  @BeforeEach
  void setUp() {
    audit = mock(ModerationAuditQueryPort.class);
    permissionVerifier = mock(ServerPermissionVerifier.class);
    service = new GetAuditLogService(audit, permissionVerifier);
  }

  @Test
  void shouldRequireTheViewAuditLogPermissionAndReturnTheEntries() {
    List<ModerationAuditEntry> expected =
        List.of(
            ModerationAuditEntry.of(
                SERVER_ID,
                "mateo",
                ModerationAction.MUTE,
                "lucia",
                Instant.parse("2026-10-06T12:00:00Z")));
    when(audit.findByServerId(SERVER_ID, 42L, 50)).thenReturn(expected);

    List<ModerationAuditEntry> result =
        service.execute(new GetAuditLogCommand(SERVER_ID, 42L, 50), REQUESTER);

    verify(permissionVerifier).require(SERVER_ID, REQUESTER, Permission.VIEW_AUDIT_LOG);
    assertThat(result).isEqualTo(expected);
  }
}
