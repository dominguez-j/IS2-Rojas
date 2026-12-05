package com.discordia.server.application.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doNothing;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.discordia.server.application.command.server.CreateServerCommand;
import com.discordia.server.application.command.server.DeleteServerCommand;
import com.discordia.server.application.command.server.GetServerCommand;
import com.discordia.server.application.command.server.GetServerDetailCommand;
import com.discordia.server.application.command.server.ListServersByUserCommand;
import com.discordia.server.application.command.server.UpdateServerCommand;
import com.discordia.server.application.port.in.server.CreateServerUseCase;
import com.discordia.server.application.port.in.server.DeleteServerUseCase;
import com.discordia.server.application.port.in.server.GetServerDetailUseCase;
import com.discordia.server.application.port.in.server.GetServerUseCase;
import com.discordia.server.application.port.in.server.ListServersByUserUseCase;
import com.discordia.server.application.port.in.server.UpdateServerUseCase;
import com.discordia.server.application.result.server.ServerWithPermissions;
import com.discordia.server.domain.model.EffectivePermissions;
import com.discordia.server.domain.model.Server;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class ServerApplicationServiceTest {

  @Mock private CreateServerUseCase createServerUseCase;

  @Mock private GetServerUseCase getServerUseCase;

  @Mock private GetServerDetailUseCase getServerDetailUseCase;

  @Mock private ListServersByUserUseCase listServersByUserUseCase;

  @Mock private UpdateServerUseCase updateServerUseCase;

  @Mock private DeleteServerUseCase deleteServerUseCase;

  @InjectMocks private ServerApplicationService serverApplicationService;

  private static final UUID SERVER_ID = UUID.fromString("00000000-0000-0000-0000-000000000001");
  private static final String OWNER_USERNAME = "owner-username";

  @Test
  void shouldCreateServerSuccessfully() {
    Instant now = Instant.now();
    Server createdServer =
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

    when(createServerUseCase.execute(any(CreateServerCommand.class))).thenReturn(createdServer);

    Server result =
        serverApplicationService.createServer("Dev Community", "Coding server", OWNER_USERNAME);

    assertThat(result).isNotNull();
    assertThat(result.serverId()).isEqualTo(SERVER_ID);
    assertThat(result.name()).isEqualTo("Dev Community");
    assertThat(result.ownerUsername()).isEqualTo(OWNER_USERNAME);

    verify(createServerUseCase)
        .execute(new CreateServerCommand("Dev Community", "Coding server", OWNER_USERNAME));
  }

  @Test
  void shouldGetServerById() {
    Instant now = Instant.now();
    Server server =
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

    when(getServerUseCase.execute(new GetServerCommand(SERVER_ID))).thenReturn(server);

    Server result = serverApplicationService.getServer(SERVER_ID);

    assertThat(result).isEqualTo(server);
  }

  @Test
  void shouldGetServerDetailWithViewerPermissions() {
    Instant now = Instant.now();
    Server server =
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
    ServerWithPermissions detail = new ServerWithPermissions(server, EffectivePermissions.none());

    when(getServerDetailUseCase.execute(new GetServerDetailCommand(SERVER_ID, "mateo")))
        .thenReturn(detail);

    ServerWithPermissions result = serverApplicationService.getServerDetail(SERVER_ID, "mateo");

    assertThat(result).isEqualTo(detail);
  }

  @Test
  void shouldListServersByUser() {
    Instant now = Instant.now();
    Server server =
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

    when(listServersByUserUseCase.execute(new ListServersByUserCommand(OWNER_USERNAME)))
        .thenReturn(List.of(server));

    List<Server> result = serverApplicationService.listServersByUser(OWNER_USERNAME);

    assertThat(result).containsExactly(server);
  }

  @Test
  void shouldUpdateServer() {
    Instant now = Instant.now();
    Server updated =
        new Server(
            SERVER_ID,
            "New name",
            "New desc",
            OWNER_USERNAME,
            null,
            now,
            OWNER_USERNAME,
            now,
            OWNER_USERNAME,
            null,
            null);

    when(updateServerUseCase.execute(
            new UpdateServerCommand(SERVER_ID, "New name", "New desc", null, OWNER_USERNAME)))
        .thenReturn(updated);

    Server result =
        serverApplicationService.updateServer(
            SERVER_ID, "New name", "New desc", null, OWNER_USERNAME);

    assertThat(result).isNotNull();
    assertThat(result.name()).isEqualTo("New name");
  }

  @Test
  void shouldDeleteServer() {
    doNothing()
        .when(deleteServerUseCase)
        .execute(new DeleteServerCommand(SERVER_ID, OWNER_USERNAME));

    serverApplicationService.deleteServer(SERVER_ID, OWNER_USERNAME);

    verify(deleteServerUseCase).execute(new DeleteServerCommand(SERVER_ID, OWNER_USERNAME));
  }
}
