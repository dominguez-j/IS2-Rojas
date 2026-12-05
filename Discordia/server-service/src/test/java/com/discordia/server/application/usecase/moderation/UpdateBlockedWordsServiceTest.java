package com.discordia.server.application.usecase.moderation;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.discordia.server.application.command.moderation.UpdateBlockedWordsCommand;
import com.discordia.server.application.port.out.BlockedWordRepositoryPort;
import com.discordia.server.application.port.out.BlockedWordSeedPort;
import com.discordia.server.application.port.out.ModerationAuditLoggerPort;
import com.discordia.server.application.service.AuthorizationChangeNotifier;
import com.discordia.server.application.usecase.authorization.ServerPermissionVerifier;
import com.discordia.server.domain.model.ModerationAction;
import com.discordia.server.domain.model.ModerationAuditEntry;
import com.discordia.server.domain.model.Permission;
import com.discordia.server.domain.model.ServerBlockedWord;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

class UpdateBlockedWordsServiceTest {

  private static final UUID SERVER_ID = UUID.fromString("00000000-0000-0000-0000-000000000500");
  private static final String REQUESTER = "mateo";
  private static final Instant NOW = Instant.parse("2026-10-06T12:00:00Z");

  private BlockedWordRepositoryPort blockedWords;
  private BlockedWordSeedPort seeds;
  private ServerPermissionVerifier permissionVerifier;
  private ModerationAuditLoggerPort audit;
  private UpdateBlockedWordsService service;

  @BeforeEach
  void setUp() {
    blockedWords = mock(BlockedWordRepositoryPort.class);
    seeds = mock(BlockedWordSeedPort.class);
    permissionVerifier = mock(ServerPermissionVerifier.class);
    audit = mock(ModerationAuditLoggerPort.class);
    service =
        new UpdateBlockedWordsService(
            blockedWords,
            seeds,
            permissionVerifier,
            audit,
            mock(AuthorizationChangeNotifier.class),
            Clock.fixed(NOW, ZoneOffset.UTC));
  }

  @Test
  void shouldRequireTheManageMessagesPermission() {
    service.execute(new UpdateBlockedWordsCommand(SERVER_ID, List.of("spam")), REQUESTER);

    verify(permissionVerifier).require(SERVER_ID, REQUESTER, Permission.MANAGE_MESSAGES);
  }

  @Test
  void shouldNormalizeDedupeSortAndReplace() {
    when(permissionVerifier.require(SERVER_ID, REQUESTER, Permission.MANAGE_MESSAGES))
        .thenReturn(REQUESTER);

    List<ServerBlockedWord> result =
        service.execute(
            new UpdateBlockedWordsCommand(SERVER_ID, List.of("Zebra", "insulto", "INSULTO")),
            REQUESTER);

    assertThat(result)
        .containsExactly(
            ServerBlockedWord.of(SERVER_ID, "insulto"), ServerBlockedWord.of(SERVER_ID, "zebra"));
    verify(blockedWords)
        .replace(
            SERVER_ID,
            List.of(
                ServerBlockedWord.of(SERVER_ID, "insulto"),
                ServerBlockedWord.of(SERVER_ID, "zebra")));
    verify(seeds).markApplied(SERVER_ID);

    ArgumentCaptor<ModerationAuditEntry> auditCaptor =
        ArgumentCaptor.forClass(ModerationAuditEntry.class);
    verify(audit).log(auditCaptor.capture());
    ModerationAuditEntry entry = auditCaptor.getValue();
    assertThat(entry.serverId()).isEqualTo(SERVER_ID);
    assertThat(entry.actor()).isEqualTo(REQUESTER);
    assertThat(entry.action()).isEqualTo(ModerationAction.BLOCKED_WORDS_UPDATED);
    assertThat(entry.wordsCount()).isEqualTo(2);
    assertThat(entry.createdAt()).isEqualTo(NOW);
  }

  @Test
  void shouldReplaceWithAnEmptyList() {
    when(permissionVerifier.require(SERVER_ID, REQUESTER, Permission.MANAGE_MESSAGES))
        .thenReturn(REQUESTER);

    List<ServerBlockedWord> result =
        service.execute(new UpdateBlockedWordsCommand(SERVER_ID, List.of()), REQUESTER);

    assertThat(result).isEmpty();
    verify(blockedWords).replace(SERVER_ID, List.of());
    verify(seeds).markApplied(SERVER_ID);
  }
}
