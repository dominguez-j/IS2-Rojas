package com.discordia.server.application.usecase.server;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.discordia.server.application.command.server.UpdateServerCommand;
import com.discordia.server.application.port.out.ModerationAuditLoggerPort;
import com.discordia.server.application.port.out.RoleRepositoryPort;
import com.discordia.server.application.port.out.ServerRepositoryPort;
import com.discordia.server.domain.exception.role.RoleServerMismatchException;
import com.discordia.server.domain.exception.server.ServerAccessDeniedException;
import com.discordia.server.domain.exception.server.ServerNotFoundException;
import com.discordia.server.domain.model.ModerationAction;
import com.discordia.server.domain.model.ModerationAuditEntry;
import com.discordia.server.domain.model.Role;
import com.discordia.server.domain.model.Server;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class UpdateServerServiceTest {

  @Mock private ServerRepositoryPort serverRepositoryPort;

  @Mock private RoleRepositoryPort roleRepositoryPort;
  @Mock private ModerationAuditLoggerPort audit;

  private UpdateServerService updateServerService;

  private static final UUID SERVER_ID = UUID.fromString("00000000-0000-0000-0000-000000000001");
  private static final String OWNER_USERNAME = "owner-username";
  private static final String OTHER_USER = "other-user";
  private static final Long EVERYONE_ROLE_ID = 1L;
  private static final Long MODERATOR_ROLE_ID = 2L;
  private static final Instant NOW = Instant.parse("2026-10-06T12:00:00Z");

  @BeforeEach
  void setUp() {
    updateServerService =
        new UpdateServerService(
            serverRepositoryPort, roleRepositoryPort, audit, Clock.fixed(NOW, ZoneOffset.UTC));
  }

  @Test
  void shouldUpdateOnlyProvidedFields() {
    Instant now = Instant.now();
    Server existing =
        new Server(
            SERVER_ID,
            "Old name",
            "Old description",
            OWNER_USERNAME,
            null,
            now,
            OWNER_USERNAME,
            now,
            OWNER_USERNAME,
            null,
            null);

    when(serverRepositoryPort.findById(SERVER_ID)).thenReturn(Optional.of(existing));
    when(serverRepositoryPort.save(any(Server.class)))
        .thenAnswer(invocation -> invocation.getArgument(0));

    Server result =
        updateServerService.execute(
            new UpdateServerCommand(SERVER_ID, "New name", null, null, OWNER_USERNAME));

    assertThat(result.serverId()).isEqualTo(SERVER_ID);
    assertThat(result.name()).isEqualTo("New name");
    assertThat(result.description()).isEqualTo("Old description");
    assertThat(result.ownerUsername()).isEqualTo(OWNER_USERNAME);
    assertThat(result.updatedBy()).isEqualTo(OWNER_USERNAME);
    assertThat(result.updatedAt()).isNotNull().isAfter(now);

    ArgumentCaptor<ModerationAuditEntry> auditCaptor =
        ArgumentCaptor.forClass(ModerationAuditEntry.class);
    verify(audit).log(auditCaptor.capture());
    ModerationAuditEntry entry = auditCaptor.getValue();
    assertThat(entry.action()).isEqualTo(ModerationAction.SERVER_UPDATED);
    assertThat(entry.oldName()).isEqualTo("Old name");
    assertThat(entry.newName()).isEqualTo("New name");
    assertThat(entry.oldDescription()).isEqualTo("Old description");
    assertThat(entry.newDescription()).isEqualTo("Old description");
    assertThat(entry.createdAt()).isEqualTo(NOW);
  }

  @Test
  void shouldKeepValuesWhenNoFieldProvided() {
    Instant now = Instant.now();
    Server existing =
        new Server(
            SERVER_ID,
            "Old name",
            "Old description",
            OWNER_USERNAME,
            null,
            now,
            OWNER_USERNAME,
            now,
            OWNER_USERNAME,
            null,
            null);

    when(serverRepositoryPort.findById(SERVER_ID)).thenReturn(Optional.of(existing));
    when(serverRepositoryPort.save(any(Server.class)))
        .thenAnswer(invocation -> invocation.getArgument(0));

    Server result =
        updateServerService.execute(
            new UpdateServerCommand(SERVER_ID, null, null, null, OWNER_USERNAME));

    assertThat(result.name()).isEqualTo("Old name");
    assertThat(result.description()).isEqualTo("Old description");
  }

  @Test
  void shouldThrowNotFoundWhenServerMissing() {
    when(serverRepositoryPort.findById(SERVER_ID)).thenReturn(Optional.empty());

    assertThatThrownBy(
            () ->
                updateServerService.execute(
                    new UpdateServerCommand(SERVER_ID, "New", null, null, OWNER_USERNAME)))
        .isInstanceOf(ServerNotFoundException.class);

    verify(serverRepositoryPort, never()).save(any(Server.class));
  }

  @Test
  void shouldThrowAccessDeniedWhenRequesterIsNotOwner() {
    Instant now = Instant.now();
    Server existing =
        new Server(
            SERVER_ID,
            "Old name",
            "Old description",
            OWNER_USERNAME,
            null,
            now,
            OWNER_USERNAME,
            now,
            OWNER_USERNAME,
            null,
            null);

    when(serverRepositoryPort.findById(SERVER_ID)).thenReturn(Optional.of(existing));

    assertThatThrownBy(
            () ->
                updateServerService.execute(
                    new UpdateServerCommand(SERVER_ID, "New", null, null, OTHER_USER)))
        .isInstanceOf(ServerAccessDeniedException.class);

    verify(serverRepositoryPort, never()).save(any(Server.class));
  }

  @Test
  void shouldFallBackToEveryoneWhenTheDefaultRoleIsRemoved() {
    // defaultRoleId 0 es "dejar el rol extra": el servidor vuelve a @everyone, que nunca puede
    // quedar en null porque es el rol que recibe todo miembro al entrar.
    when(serverRepositoryPort.findById(SERVER_ID))
        .thenReturn(Optional.of(server(MODERATOR_ROLE_ID)));
    when(roleRepositoryPort.findByServerId(SERVER_ID))
        .thenReturn(List.of(everyoneRole(), role(MODERATOR_ROLE_ID, "Moderador", 1)));
    when(serverRepositoryPort.save(any(Server.class)))
        .thenAnswer(invocation -> invocation.getArgument(0));

    Server result =
        updateServerService.execute(
            new UpdateServerCommand(SERVER_ID, null, null, 0L, OWNER_USERNAME));

    assertThat(result.defaultRoleId()).isEqualTo(EVERYONE_ROLE_ID);
  }

  @Test
  void shouldKeepTheCurrentDefaultRoleWhenTheFieldIsAbsent() {
    when(serverRepositoryPort.findById(SERVER_ID))
        .thenReturn(Optional.of(server(MODERATOR_ROLE_ID)));
    when(serverRepositoryPort.save(any(Server.class)))
        .thenAnswer(invocation -> invocation.getArgument(0));

    Server result =
        updateServerService.execute(
            new UpdateServerCommand(SERVER_ID, null, null, null, OWNER_USERNAME));

    assertThat(result.defaultRoleId()).isEqualTo(MODERATOR_ROLE_ID);
  }

  @Test
  void shouldSetAnExtraRoleOfTheSameServerAsDefault() {
    when(serverRepositoryPort.findById(SERVER_ID))
        .thenReturn(Optional.of(server(EVERYONE_ROLE_ID)));
    when(roleRepositoryPort.findById(MODERATOR_ROLE_ID))
        .thenReturn(Optional.of(role(MODERATOR_ROLE_ID, "Moderador", 1)));
    when(serverRepositoryPort.save(any(Server.class)))
        .thenAnswer(invocation -> invocation.getArgument(0));

    Server result =
        updateServerService.execute(
            new UpdateServerCommand(SERVER_ID, null, null, MODERATOR_ROLE_ID, OWNER_USERNAME));

    assertThat(result.defaultRoleId()).isEqualTo(MODERATOR_ROLE_ID);
  }

  @Test
  void shouldRejectADefaultRoleFromAnotherServer() {
    when(serverRepositoryPort.findById(SERVER_ID))
        .thenReturn(Optional.of(server(EVERYONE_ROLE_ID)));
    when(roleRepositoryPort.findById(MODERATOR_ROLE_ID))
        .thenReturn(Optional.of(role(MODERATOR_ROLE_ID, "Moderador", 1, UUID.randomUUID())));

    assertThatThrownBy(
            () ->
                updateServerService.execute(
                    new UpdateServerCommand(
                        SERVER_ID, null, null, MODERATOR_ROLE_ID, OWNER_USERNAME)))
        .isInstanceOf(RoleServerMismatchException.class);

    verify(serverRepositoryPort, never()).save(any(Server.class));
  }

  private Server server(Long defaultRoleId) {
    Instant now = Instant.now();
    return new Server(
        SERVER_ID,
        "Comunidad Dev",
        "Servidor de pruebas",
        OWNER_USERNAME,
        defaultRoleId,
        now,
        OWNER_USERNAME,
        now,
        OWNER_USERNAME,
        null,
        null);
  }

  private Role everyoneRole() {
    return role(EVERYONE_ROLE_ID, Role.EVERYONE_NAME, Role.EVERYONE_POSITION);
  }

  private Role role(Long roleId, String name, int position) {
    return role(roleId, name, position, SERVER_ID);
  }

  private Role role(Long roleId, String name, int position, UUID serverId) {
    Instant now = Instant.now();
    return new Role(
        roleId,
        serverId,
        name,
        "#99AAB5",
        position,
        now,
        OWNER_USERNAME,
        now,
        OWNER_USERNAME,
        null,
        null);
  }
}
