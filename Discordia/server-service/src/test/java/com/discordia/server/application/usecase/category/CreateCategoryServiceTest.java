package com.discordia.server.application.usecase.category;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.discordia.server.application.command.category.CreateCategoryCommand;
import com.discordia.server.application.port.out.CategoryRepositoryPort;
import com.discordia.server.application.port.out.MemberRoleRepositoryPort;
import com.discordia.server.application.port.out.ModerationAuditLoggerPort;
import com.discordia.server.application.port.out.RolePermissionRepositoryPort;
import com.discordia.server.application.port.out.RoleRepositoryPort;
import com.discordia.server.application.port.out.ServerMemberRepositoryPort;
import com.discordia.server.application.port.out.ServerMuteRepositoryPort;
import com.discordia.server.application.port.out.ServerRepositoryPort;
import com.discordia.server.application.usecase.authorization.ServerPermissionVerifier;
import com.discordia.server.domain.exception.category.CategoryAlreadyExistsException;
import com.discordia.server.domain.exception.server.ServerAccessDeniedException;
import com.discordia.server.domain.exception.server.ServerNotFoundException;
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

class CreateCategoryServiceTest {

  private CategoryRepositoryPort categoryRepositoryPort;
  private ServerRepositoryPort serverRepositoryPort;
  private ServerMemberRepositoryPort serverMemberRepositoryPort;
  private MemberRoleRepositoryPort memberRoleRepositoryPort;
  private RolePermissionRepositoryPort rolePermissionRepositoryPort;
  private RoleRepositoryPort roleRepositoryPort;

  private ModerationAuditLoggerPort audit;
  private CreateCategoryService service;

  private static final UUID SERVER_ID = UUID.fromString("00000000-0000-0000-0000-000000000100");
  private static final String OWNER = "mateo";
  private static final Instant NOW = Instant.parse("2026-10-06T12:00:00Z");

  @BeforeEach
  void setUp() {
    categoryRepositoryPort = org.mockito.Mockito.mock(CategoryRepositoryPort.class);
    serverRepositoryPort = org.mockito.Mockito.mock(ServerRepositoryPort.class);
    serverMemberRepositoryPort = org.mockito.Mockito.mock(ServerMemberRepositoryPort.class);
    memberRoleRepositoryPort = org.mockito.Mockito.mock(MemberRoleRepositoryPort.class);
    rolePermissionRepositoryPort = org.mockito.Mockito.mock(RolePermissionRepositoryPort.class);
    roleRepositoryPort = org.mockito.Mockito.mock(RoleRepositoryPort.class);
    audit = org.mockito.Mockito.mock(ModerationAuditLoggerPort.class);
    service =
        new CreateCategoryService(
            categoryRepositoryPort,
            serverRepositoryPort,
            verifier(),
            audit,
            Clock.fixed(NOW, ZoneOffset.UTC));
  }

  @Test
  void shouldCreateCategoryForOwner() {
    when(serverRepositoryPort.findById(SERVER_ID)).thenReturn(Optional.of(server()));
    when(categoryRepositoryPort.findMaxPositionByServerId(SERVER_ID)).thenReturn(1);
    when(categoryRepositoryPort.existsByServerIdAndNameIgnoreCase(SERVER_ID, "off-topic"))
        .thenReturn(false);
    when(categoryRepositoryPort.save(any(Category.class)))
        .thenAnswer(invocation -> invocation.getArgument(0));

    Category result = service.execute(new CreateCategoryCommand(SERVER_ID, "off-topic"), OWNER);

    assertThat(result.name()).isEqualTo("off-topic");
    assertThat(result.position()).isEqualTo(2);
    assertThat(result.createdBy()).isEqualTo(OWNER);
    verify(categoryRepositoryPort).save(any(Category.class));

    ArgumentCaptor<ModerationAuditEntry> auditCaptor =
        ArgumentCaptor.forClass(ModerationAuditEntry.class);
    verify(audit).log(auditCaptor.capture());
    ModerationAuditEntry entry = auditCaptor.getValue();
    assertThat(entry.serverId()).isEqualTo(SERVER_ID);
    assertThat(entry.actor()).isEqualTo(OWNER);
    assertThat(entry.action()).isEqualTo(ModerationAction.CATEGORY_CREATED);
    assertThat(entry.categoryId()).isEqualTo(result.categoryId());
    assertThat(entry.target()).isEqualTo("off-topic");
    assertThat(entry.createdAt()).isEqualTo(NOW);
  }

  @Test
  void shouldRejectNonOwner() {
    when(serverRepositoryPort.findById(SERVER_ID)).thenReturn(Optional.of(server()));

    assertThatThrownBy(
            () -> service.execute(new CreateCategoryCommand(SERVER_ID, "off-topic"), "other"))
        .isInstanceOf(ServerAccessDeniedException.class);

    verify(categoryRepositoryPort, never()).save(any());
  }

  @Test
  void shouldRejectDuplicatedName() {
    when(serverRepositoryPort.findById(SERVER_ID)).thenReturn(Optional.of(server()));
    when(categoryRepositoryPort.findMaxPositionByServerId(SERVER_ID)).thenReturn(-1);
    when(categoryRepositoryPort.existsByServerIdAndNameIgnoreCase(SERVER_ID, "off-topic"))
        .thenReturn(true);

    assertThatThrownBy(
            () -> service.execute(new CreateCategoryCommand(SERVER_ID, "off-topic"), OWNER))
        .isInstanceOf(CategoryAlreadyExistsException.class);
  }

  @Test
  void shouldFailWhenServerDoesNotExist() {
    when(serverRepositoryPort.findById(SERVER_ID)).thenReturn(Optional.empty());

    assertThatThrownBy(
            () -> service.execute(new CreateCategoryCommand(SERVER_ID, "off-topic"), OWNER))
        .isInstanceOf(ServerNotFoundException.class);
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
