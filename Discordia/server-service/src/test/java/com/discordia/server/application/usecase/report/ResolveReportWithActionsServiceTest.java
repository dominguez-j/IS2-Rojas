package com.discordia.server.application.usecase.report;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.discordia.server.application.command.report.ResolveReportWithActionsCommand;
import com.discordia.server.application.port.in.member.BanMemberUseCase;
import com.discordia.server.application.port.in.member.KickMemberUseCase;
import com.discordia.server.application.port.in.member.MuteMemberUseCase;
import com.discordia.server.application.port.out.MessageDeletionPort;
import com.discordia.server.application.port.out.ModerationAuditLoggerPort;
import com.discordia.server.application.port.out.ServerReportRepositoryPort;
import com.discordia.server.application.usecase.authorization.ServerPermissionVerifier;
import com.discordia.server.domain.exception.member.MemberHierarchyViolationException;
import com.discordia.server.domain.exception.report.MessageDeletionFailedException;
import com.discordia.server.domain.model.ReportStatus;
import com.discordia.server.domain.model.ReportTargetType;
import com.discordia.server.domain.model.ServerReport;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class ResolveReportWithActionsServiceTest {

  private static final UUID SERVER_ID = UUID.fromString("00000000-0000-0000-0000-000000000a00");
  private static final UUID CHANNEL_ID = UUID.fromString("00000000-0000-0000-0000-000000000c00");
  private static final UUID MESSAGE_ID = UUID.fromString("00000000-0000-0000-0000-000000000d00");
  private static final Instant NOW = Instant.parse("2026-10-06T12:00:00Z");

  private ServerReportRepositoryPort reports;
  private MessageDeletionPort messageDeletion;
  private MuteMemberUseCase muteMember;
  private ModerationAuditLoggerPort audit;
  private ResolveReportWithActionsService service;
  private ServerReport pending;

  @BeforeEach
  void setUp() {
    reports = mock(ServerReportRepositoryPort.class);
    messageDeletion = mock(MessageDeletionPort.class);
    muteMember = mock(MuteMemberUseCase.class);
    audit = mock(ModerationAuditLoggerPort.class);
    pending =
        new ServerReport(
            7L,
            SERVER_ID,
            "mateo",
            ReportTargetType.MESSAGE,
            MESSAGE_ID.toString(),
            CHANNEL_ID,
            "Spam",
            "lucia: spam",
            ReportStatus.PENDING,
            NOW,
            null,
            null,
            null,
            null);
    when(reports.findByIdAndServerId(7L, SERVER_ID)).thenReturn(Optional.of(pending));
    when(reports.findByServerIdAndTarget(
            SERVER_ID, ReportTargetType.MESSAGE, MESSAGE_ID.toString()))
        .thenReturn(List.of(pending));

    service =
        new ResolveReportWithActionsService(
            reports,
            mock(ServerPermissionVerifier.class),
            muteMember,
            mock(BanMemberUseCase.class),
            mock(KickMemberUseCase.class),
            messageDeletion,
            audit,
            Clock.fixed(NOW, ZoneOffset.UTC));
  }

  @Test
  void resolvesReportOnlyAfterMessagingConfirmsDeletion() {
    when(messageDeletion.deleteMessage(MESSAGE_ID, CHANNEL_ID, "ana")).thenReturn(true);

    service.execute(deleteCommand(), "ana");

    verify(messageDeletion).deleteMessage(MESSAGE_ID, CHANNEL_ID, "ana");
    verify(reports)
        .save(
            org.mockito.ArgumentMatchers.argThat(
                report ->
                    report.status() == ReportStatus.RESOLVED
                        && "message_deleted".equals(report.actionTaken())));
  }

  @Test
  void keepsReportPendingWhenMessagingDoesNotConfirmDeletion() {
    when(messageDeletion.deleteMessage(MESSAGE_ID, CHANNEL_ID, "ana")).thenReturn(false);

    assertThatThrownBy(() -> service.execute(deleteCommand(), "ana"))
        .isInstanceOf(MessageDeletionFailedException.class);

    verify(reports, never()).save(org.mockito.ArgumentMatchers.any());
    verify(audit, never()).log(org.mockito.ArgumentMatchers.any());
  }

  @Test
  void recordsBothActionsWhenDeletingAndMuting() {
    when(messageDeletion.deleteMessage(MESSAGE_ID, CHANNEL_ID, "ana")).thenReturn(true);
    ResolveReportWithActionsCommand command =
        new ResolveReportWithActionsCommand(
            SERVER_ID,
            7L,
            "resolved",
            true,
            CHANNEL_ID.toString(),
            MESSAGE_ID.toString(),
            "lucia",
            true,
            3600,
            null,
            false,
            null,
            false,
            null);

    service.execute(command, "ana");

    verify(muteMember)
        .execute(org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.eq("ana"));
    verify(reports)
        .save(
            org.mockito.ArgumentMatchers.argThat(
                report -> "message_deleted,user_muted".equals(report.actionTaken())));
  }

  @Test
  void doesNotDeleteTheMessageWhenMutingFails() {
    // El caso reportado: antes el mensaje se borraba primero en Messaging y, si el silencio
    // fallaba después, la transacción se revertía pero el mensaje ya no volvía.
    org.mockito.Mockito.doThrow(
            new MemberHierarchyViolationException(
                "Cannot moderate a member with an equal or higher role in the hierarchy"))
        .when(muteMember)
        .execute(org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.eq("ana"));

    assertThatThrownBy(() -> service.execute(deleteAndMuteCommand(), "ana"))
        .isInstanceOf(MemberHierarchyViolationException.class);

    verify(messageDeletion, never())
        .deleteMessage(
            org.mockito.ArgumentMatchers.any(),
            org.mockito.ArgumentMatchers.any(),
            org.mockito.ArgumentMatchers.any());
    verify(reports, never()).save(org.mockito.ArgumentMatchers.any());
    verify(audit, never()).log(org.mockito.ArgumentMatchers.any());
  }

  @Test
  void deletesTheMessageLastAndFailsWithoutResolvingWhenMessagingDoesNotConfirm() {
    when(messageDeletion.deleteMessage(MESSAGE_ID, CHANNEL_ID, "ana")).thenReturn(false);

    assertThatThrownBy(() -> service.execute(deleteAndMuteCommand(), "ana"))
        .isInstanceOf(MessageDeletionFailedException.class);

    // El silencio va antes y vive en la transacción: la excepción lo revierte.
    org.mockito.InOrder order = org.mockito.Mockito.inOrder(muteMember, messageDeletion);
    order
        .verify(muteMember)
        .execute(org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.eq("ana"));
    order.verify(messageDeletion).deleteMessage(MESSAGE_ID, CHANNEL_ID, "ana");
    verify(reports, never()).save(org.mockito.ArgumentMatchers.any());
    verify(audit, never()).log(org.mockito.ArgumentMatchers.any());
  }

  @Test
  void rejectsAnInvalidMessageIdBeforeApplyingAnyAction() {
    ResolveReportWithActionsCommand command =
        new ResolveReportWithActionsCommand(
            SERVER_ID,
            7L,
            "resolved",
            true,
            CHANNEL_ID.toString(),
            "no-es-un-uuid",
            "lucia",
            true,
            3600,
            null,
            false,
            null,
            false,
            null);

    assertThatThrownBy(() -> service.execute(command, "ana"))
        .isInstanceOf(MessageDeletionFailedException.class)
        .hasMessage("The reported message id is invalid");

    verify(muteMember, never())
        .execute(org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.any());
    verify(messageDeletion, never())
        .deleteMessage(
            org.mockito.ArgumentMatchers.any(),
            org.mockito.ArgumentMatchers.any(),
            org.mockito.ArgumentMatchers.any());
    verify(reports, never()).save(org.mockito.ArgumentMatchers.any());
  }

  private ResolveReportWithActionsCommand deleteAndMuteCommand() {
    return new ResolveReportWithActionsCommand(
        SERVER_ID,
        7L,
        "resolved",
        true,
        CHANNEL_ID.toString(),
        MESSAGE_ID.toString(),
        "lucia",
        true,
        3600,
        null,
        false,
        null,
        false,
        null);
  }

  private ResolveReportWithActionsCommand deleteCommand() {
    return new ResolveReportWithActionsCommand(
        SERVER_ID,
        7L,
        "resolved",
        true,
        CHANNEL_ID.toString(),
        MESSAGE_ID.toString(),
        null,
        false,
        null,
        null,
        false,
        null,
        false,
        null);
  }
}
