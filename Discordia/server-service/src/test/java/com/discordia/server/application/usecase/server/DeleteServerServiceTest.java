package com.discordia.server.application.usecase.server;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.discordia.server.application.command.server.DeleteServerCommand;
import com.discordia.server.application.port.out.CategoryRepositoryPort;
import com.discordia.server.application.port.out.ChannelDeletionEventPort;
import com.discordia.server.application.port.out.ChannelRepositoryPort;
import com.discordia.server.application.port.out.PushPermissionChanges;
import com.discordia.server.application.port.out.ServerDeletionJobPort;
import com.discordia.server.application.port.out.ServerRepositoryPort;
import com.discordia.server.domain.exception.server.ServerAccessDeniedException;
import com.discordia.server.domain.exception.server.ServerNotFoundException;
import com.discordia.server.domain.model.Channel;
import com.discordia.server.domain.model.Server;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.beans.factory.ObjectProvider;

@ExtendWith(MockitoExtension.class)
class DeleteServerServiceTest {

  @Mock private ServerRepositoryPort serverRepositoryPort;
  @Mock private CategoryRepositoryPort categoryRepositoryPort;
  @Mock private ChannelRepositoryPort channelRepositoryPort;
  @Mock private ChannelDeletionEventPort channelDeletionEventPort;
  @Mock private ServerDeletionJobPort serverDeletionJobPort;

  @Mock private ObjectProvider<PushPermissionChanges> pushPermissionChanges;
  @InjectMocks private DeleteServerService deleteServerService;

  private static final UUID SERVER_ID = UUID.fromString("00000000-0000-0000-0000-000000000001");
  private static final String OWNER_USERNAME = "owner-username";
  private static final String OTHER_USER = "other-user";

  @Test
  void shouldLogicallyDeleteServerAndEnqueueCleanupWhenOwner() {
    Instant now = Instant.now();
    Server existing =
        new Server(
            SERVER_ID,
            "Dev Community",
            "Coding server",
            OWNER_USERNAME,
            null,
            now,
            OWNER_USERNAME,
            now,
            OWNER_USERNAME,
            null,
            null);

    when(serverRepositoryPort.findById(SERVER_ID)).thenReturn(Optional.of(existing));
    when(serverRepositoryPort.save(any(Server.class))).thenAnswer(inv -> inv.getArgument(0));
    Channel first = channel("00000000-0000-0000-0000-000000000011", "general");
    Channel second = channel("00000000-0000-0000-0000-000000000012", "voz");
    when(channelRepositoryPort.findByServerId(SERVER_ID)).thenReturn(List.of(first, second));

    deleteServerService.execute(new DeleteServerCommand(SERVER_ID, OWNER_USERNAME));

    verify(serverRepositoryPort).save(any(Server.class));
    verify(categoryRepositoryPort).softDeleteByServerId(SERVER_ID, OWNER_USERNAME);
    verify(channelRepositoryPort).softDeleteByServerId(SERVER_ID, OWNER_USERNAME);
    verify(channelDeletionEventPort).channelDeleted(first.channelId(), SERVER_ID, OWNER_USERNAME);
    verify(channelDeletionEventPort).channelDeleted(second.channelId(), SERVER_ID, OWNER_USERNAME);
    verify(serverDeletionJobPort).enqueue(eq(SERVER_ID), eq(OWNER_USERNAME), any());
  }

  @Test
  void shouldEnqueueCleanupWhenStaffDeletes() {
    Instant now = Instant.now();
    Server existing =
        new Server(
            SERVER_ID,
            "Dev Community",
            "Coding server",
            OWNER_USERNAME,
            null,
            now,
            OWNER_USERNAME,
            now,
            OWNER_USERNAME,
            null,
            null);

    when(serverRepositoryPort.findById(SERVER_ID)).thenReturn(Optional.of(existing));
    when(serverRepositoryPort.save(any(Server.class))).thenAnswer(inv -> inv.getArgument(0));
    when(channelRepositoryPort.findByServerId(SERVER_ID)).thenReturn(List.of());

    deleteServerService.deleteAsStaff(SERVER_ID, "operator");

    verify(serverDeletionJobPort).enqueue(eq(SERVER_ID), eq("operator"), any());
  }

  @Test
  void shouldThrowNotFoundWhenServerMissing() {
    when(serverRepositoryPort.findById(SERVER_ID)).thenReturn(Optional.empty());

    assertThatThrownBy(
            () -> deleteServerService.execute(new DeleteServerCommand(SERVER_ID, OWNER_USERNAME)))
        .isInstanceOf(ServerNotFoundException.class);

    verify(serverRepositoryPort, never()).save(any(Server.class));
  }

  @Test
  void shouldThrowNotFoundWhenServerAlreadyDeleted() {
    when(serverRepositoryPort.findById(SERVER_ID)).thenReturn(Optional.empty());

    assertThatThrownBy(
            () -> deleteServerService.execute(new DeleteServerCommand(SERVER_ID, OWNER_USERNAME)))
        .isInstanceOf(ServerNotFoundException.class)
        .hasMessage("Server not found with id " + SERVER_ID);

    verify(serverRepositoryPort, never()).save(any(Server.class));
  }

  @Test
  void shouldThrowAccessDeniedWhenRequesterIsNotOwner() {
    Instant now = Instant.now();
    Server existing =
        new Server(
            SERVER_ID,
            "Dev Community",
            "Coding server",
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
            () -> deleteServerService.execute(new DeleteServerCommand(SERVER_ID, OTHER_USER)))
        .isInstanceOf(ServerAccessDeniedException.class);

    verify(serverRepositoryPort, never()).save(any(Server.class));
  }

  private Channel channel(String channelId, String name) {
    Instant now = Instant.now();
    return new Channel(
        UUID.fromString(channelId),
        SERVER_ID,
        null,
        0,
        name,
        null,
        Channel.ChannelType.TEXT,
        now,
        OWNER_USERNAME,
        now,
        OWNER_USERNAME,
        null,
        null);
  }
}
