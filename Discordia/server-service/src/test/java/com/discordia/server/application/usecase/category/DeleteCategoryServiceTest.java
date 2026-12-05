package com.discordia.server.application.usecase.category;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.discordia.server.application.command.category.DeleteCategoryCommand;
import com.discordia.server.application.port.out.CategoryRepositoryPort;
import com.discordia.server.application.port.out.ChannelRepositoryPort;
import com.discordia.server.application.port.out.MemberRoleRepositoryPort;
import com.discordia.server.application.port.out.ModerationAuditLoggerPort;
import com.discordia.server.application.port.out.RolePermissionRepositoryPort;
import com.discordia.server.application.port.out.RoleRepositoryPort;
import com.discordia.server.application.port.out.ServerMemberRepositoryPort;
import com.discordia.server.application.port.out.ServerMuteRepositoryPort;
import com.discordia.server.application.port.out.ServerRepositoryPort;
import com.discordia.server.application.service.ChannelOrderingService;
import com.discordia.server.application.usecase.authorization.ServerPermissionVerifier;
import com.discordia.server.domain.exception.category.CategoryNotFoundException;
import com.discordia.server.domain.exception.server.ServerAccessDeniedException;
import com.discordia.server.domain.model.Category;
import com.discordia.server.domain.model.ModerationAction;
import com.discordia.server.domain.model.ModerationAuditEntry;
import com.discordia.server.domain.model.Server;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

class DeleteCategoryServiceTest {

  private CategoryRepositoryPort categoryRepositoryPort;
  private ChannelRepositoryPort channelRepositoryPort;
  private ServerRepositoryPort serverRepositoryPort;
  private ServerMemberRepositoryPort serverMemberRepositoryPort;
  private MemberRoleRepositoryPort memberRoleRepositoryPort;
  private RolePermissionRepositoryPort rolePermissionRepositoryPort;
  private RoleRepositoryPort roleRepositoryPort;

  private ChannelOrderingService channelOrderingService;
  private ModerationAuditLoggerPort audit;
  private DeleteCategoryService service;

  private static final UUID SERVER_ID = UUID.fromString("00000000-0000-0000-0000-000000000100");
  private static final UUID CATEGORY_ID = UUID.fromString("00000000-0000-0000-0000-000000000010");
  private static final String OWNER = "mateo";
  private static final Instant NOW = Instant.parse("2026-10-06T12:00:00Z");

  @BeforeEach
  void setUp() {
    categoryRepositoryPort = org.mockito.Mockito.mock(CategoryRepositoryPort.class);
    channelRepositoryPort = org.mockito.Mockito.mock(ChannelRepositoryPort.class);
    serverRepositoryPort = org.mockito.Mockito.mock(ServerRepositoryPort.class);
    serverMemberRepositoryPort = org.mockito.Mockito.mock(ServerMemberRepositoryPort.class);
    memberRoleRepositoryPort = org.mockito.Mockito.mock(MemberRoleRepositoryPort.class);
    rolePermissionRepositoryPort = org.mockito.Mockito.mock(RolePermissionRepositoryPort.class);
    roleRepositoryPort = org.mockito.Mockito.mock(RoleRepositoryPort.class);
    channelOrderingService = org.mockito.Mockito.mock(ChannelOrderingService.class);
    audit = org.mockito.Mockito.mock(ModerationAuditLoggerPort.class);
    service =
        new DeleteCategoryService(
            categoryRepositoryPort,
            channelRepositoryPort,
            serverRepositoryPort,
            channelOrderingService,
            verifier(),
            audit,
            Clock.fixed(NOW, ZoneOffset.UTC));
  }

  @Test
  void shouldHardDeleteCategoryAfterUnassigningChannels() {
    when(categoryRepositoryPort.findById(CATEGORY_ID)).thenReturn(Optional.of(category()));
    when(serverRepositoryPort.findById(SERVER_ID)).thenReturn(Optional.of(server()));

    service.execute(new DeleteCategoryCommand(CATEGORY_ID, OWNER));

    verify(channelRepositoryPort).unassignCategory(CATEGORY_ID, OWNER);
    verify(channelOrderingService).reindex(SERVER_ID, null, OWNER);
    verify(categoryRepositoryPort).deleteById(CATEGORY_ID);

    ArgumentCaptor<ModerationAuditEntry> auditCaptor =
        ArgumentCaptor.forClass(ModerationAuditEntry.class);
    verify(audit).log(auditCaptor.capture());
    ModerationAuditEntry entry = auditCaptor.getValue();
    assertThat(entry.serverId()).isEqualTo(SERVER_ID);
    assertThat(entry.actor()).isEqualTo(OWNER);
    assertThat(entry.action()).isEqualTo(ModerationAction.CATEGORY_DELETED);
    assertThat(entry.categoryId()).isEqualTo(CATEGORY_ID);
    assertThat(entry.target()).isEqualTo("general");
    assertThat(entry.createdAt()).isEqualTo(NOW);
  }

  @Test
  void shouldRejectNonOwner() {
    when(categoryRepositoryPort.findById(CATEGORY_ID)).thenReturn(Optional.of(category()));
    when(serverRepositoryPort.findById(SERVER_ID)).thenReturn(Optional.of(server()));

    assertThatThrownBy(() -> service.execute(new DeleteCategoryCommand(CATEGORY_ID, "other")))
        .isInstanceOf(ServerAccessDeniedException.class);

    verify(channelRepositoryPort, never()).unassignCategory(any(), any());
    verify(categoryRepositoryPort, never()).deleteById(any());
  }

  @Test
  void shouldFailWhenCategoryDoesNotExist() {
    when(categoryRepositoryPort.findById(CATEGORY_ID)).thenReturn(Optional.empty());

    assertThatThrownBy(() -> service.execute(new DeleteCategoryCommand(CATEGORY_ID, OWNER)))
        .isInstanceOf(CategoryNotFoundException.class);
  }

  private Category category() {
    Instant now = Instant.now();
    return new Category(CATEGORY_ID, SERVER_ID, "general", 0, now, OWNER, now, OWNER, null, null);
  }

  private Server server() {
    Instant now = Instant.now();
    return new Server(SERVER_ID, "server", null, OWNER, null, now, OWNER, now, OWNER, null, null);
  }

  private ServerPermissionVerifier verifier() {
    return new ServerPermissionVerifier(
        serverMemberRepositoryPort,
        memberRoleRepositoryPort,
        rolePermissionRepositoryPort,
        org.mockito.Mockito.mock(ServerMuteRepositoryPort.class),
        serverRepositoryPort,
        Clock.systemUTC());
  }
}
