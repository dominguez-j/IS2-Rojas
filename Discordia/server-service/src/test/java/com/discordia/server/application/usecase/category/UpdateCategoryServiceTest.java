package com.discordia.server.application.usecase.category;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.discordia.server.application.command.category.UpdateCategoryCommand;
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
import com.discordia.server.domain.exception.category.CategoryNotFoundException;
import com.discordia.server.domain.exception.server.ServerAccessDeniedException;
import com.discordia.server.domain.model.Category;
import com.discordia.server.domain.model.ModerationAction;
import com.discordia.server.domain.model.ModerationAuditEntry;
import com.discordia.server.domain.model.Server;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

class UpdateCategoryServiceTest {

  private CategoryRepositoryPort categoryRepositoryPort;
  private ServerRepositoryPort serverRepositoryPort;
  private ServerMemberRepositoryPort serverMemberRepositoryPort;
  private MemberRoleRepositoryPort memberRoleRepositoryPort;
  private RolePermissionRepositoryPort rolePermissionRepositoryPort;
  private RoleRepositoryPort roleRepositoryPort;

  private ModerationAuditLoggerPort audit;
  private UpdateCategoryService service;

  private static final UUID SERVER_ID = UUID.fromString("00000000-0000-0000-0000-000000000100");
  private static final UUID CATEGORY_ID = UUID.fromString("00000000-0000-0000-0000-000000000010");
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
        new UpdateCategoryService(
            categoryRepositoryPort,
            serverRepositoryPort,
            verifier(),
            audit,
            Clock.fixed(NOW, ZoneOffset.UTC));
  }

  @Test
  void shouldRenameCategoryForOwner() {
    Category category = category(CATEGORY_ID, "general", 0);
    when(categoryRepositoryPort.findById(CATEGORY_ID)).thenReturn(Optional.of(category));
    when(serverRepositoryPort.findById(SERVER_ID)).thenReturn(Optional.of(server()));
    when(categoryRepositoryPort.existsByServerIdAndNameIgnoreCase(SERVER_ID, "off-topic"))
        .thenReturn(false);
    when(categoryRepositoryPort.save(any(Category.class)))
        .thenAnswer(invocation -> invocation.getArgument(0));

    Category result =
        service.execute(new UpdateCategoryCommand(CATEGORY_ID, "off-topic", null), OWNER);

    assertThat(result.name()).isEqualTo("off-topic");

    ArgumentCaptor<ModerationAuditEntry> auditCaptor =
        ArgumentCaptor.forClass(ModerationAuditEntry.class);
    verify(audit).log(auditCaptor.capture());
    ModerationAuditEntry entry = auditCaptor.getValue();
    assertThat(entry.serverId()).isEqualTo(SERVER_ID);
    assertThat(entry.actor()).isEqualTo(OWNER);
    assertThat(entry.action()).isEqualTo(ModerationAction.CATEGORY_UPDATED);
    assertThat(entry.categoryId()).isEqualTo(CATEGORY_ID);
    assertThat(entry.target()).isEqualTo("off-topic");
    assertThat(entry.createdAt()).isEqualTo(NOW);
  }

  @Test
  void shouldRejectDuplicatedRename() {
    Category category = category(CATEGORY_ID, "general", 0);
    when(categoryRepositoryPort.findById(CATEGORY_ID)).thenReturn(Optional.of(category));
    when(serverRepositoryPort.findById(SERVER_ID)).thenReturn(Optional.of(server()));
    when(categoryRepositoryPort.existsByServerIdAndNameIgnoreCase(SERVER_ID, "off-topic"))
        .thenReturn(true);

    assertThatThrownBy(
            () -> service.execute(new UpdateCategoryCommand(CATEGORY_ID, "off-topic", null), OWNER))
        .isInstanceOf(CategoryAlreadyExistsException.class);
  }

  @Test
  void shouldReorderCategories() {
    Category first = category(CATEGORY_ID, "general", 0);
    Category second = category(UUID.randomUUID(), "voice", 1);
    Category third = category(UUID.randomUUID(), "off-topic", 2);
    when(categoryRepositoryPort.findById(CATEGORY_ID)).thenReturn(Optional.of(first));
    when(serverRepositoryPort.findById(SERVER_ID)).thenReturn(Optional.of(server()));
    when(categoryRepositoryPort.findByServerId(SERVER_ID))
        .thenReturn(List.of(first, second, third));
    when(categoryRepositoryPort.save(any(Category.class)))
        .thenAnswer(invocation -> invocation.getArgument(0));

    Category result = service.execute(new UpdateCategoryCommand(CATEGORY_ID, null, 2), OWNER);

    assertThat(result.position()).isEqualTo(2);

    ArgumentCaptor<Category> captor = ArgumentCaptor.forClass(Category.class);
    verify(categoryRepositoryPort, org.mockito.Mockito.times(3)).save(captor.capture());
    assertThat(captor.getAllValues().stream().map(Category::position)).containsExactly(0, 1, 2);
  }

  @Test
  void shouldRejectNonOwner() {
    Category category = category(CATEGORY_ID, "general", 0);
    when(categoryRepositoryPort.findById(CATEGORY_ID)).thenReturn(Optional.of(category));
    when(serverRepositoryPort.findById(SERVER_ID)).thenReturn(Optional.of(server()));

    assertThatThrownBy(
            () -> service.execute(new UpdateCategoryCommand(CATEGORY_ID, "x", null), "other"))
        .isInstanceOf(ServerAccessDeniedException.class);
  }

  @Test
  void shouldFailWhenCategoryDoesNotExist() {
    when(categoryRepositoryPort.findById(CATEGORY_ID)).thenReturn(Optional.empty());

    assertThatThrownBy(
            () -> service.execute(new UpdateCategoryCommand(CATEGORY_ID, "x", null), OWNER))
        .isInstanceOf(CategoryNotFoundException.class);
  }

  private Category category(UUID id, String name, int position) {
    Instant now = Instant.now();
    return new Category(id, SERVER_ID, name, position, now, OWNER, now, OWNER, null, null);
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
