package com.discordia.server.application.usecase.server;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.discordia.server.application.command.server.GetServerDetailCommand;
import com.discordia.server.application.port.out.ServerRepositoryPort;
import com.discordia.server.application.result.server.ServerWithPermissions;
import com.discordia.server.application.usecase.authorization.ServerPermissionVerifier;
import com.discordia.server.domain.exception.server.ServerNotFoundException;
import com.discordia.server.domain.model.EffectivePermissions;
import com.discordia.server.domain.model.Permission;
import com.discordia.server.domain.model.Server;
import java.time.Instant;
import java.util.EnumSet;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class GetServerDetailServiceTest {

  @Mock private ServerRepositoryPort serverRepositoryPort;

  @Mock private ServerPermissionVerifier permissionVerifier;

  @InjectMocks private GetServerDetailService getServerDetailService;

  private static final UUID SERVER_ID = UUID.fromString("00000000-0000-0000-0000-000000000001");
  private static final String OWNER_USERNAME = "owner-username";

  @Test
  void shouldReturnServerWithViewerPermissions() {
    Server server = server();
    EffectivePermissions viewerPermissions =
        EffectivePermissions.of(EnumSet.of(Permission.MANAGE_CHANNELS, Permission.VIEW_CHANNELS));

    when(serverRepositoryPort.findById(SERVER_ID)).thenReturn(Optional.of(server));
    when(permissionVerifier.permissionsOf(server, "mateo")).thenReturn(viewerPermissions);

    ServerWithPermissions result =
        getServerDetailService.execute(new GetServerDetailCommand(SERVER_ID, "mateo"));

    assertThat(result.server()).isEqualTo(server);
    assertThat(result.viewerPermissions()).isEqualTo(viewerPermissions);
  }

  @Test
  void shouldThrowNotFoundWithoutResolvingPermissions() {
    when(serverRepositoryPort.findById(SERVER_ID)).thenReturn(Optional.empty());

    assertThatThrownBy(
            () -> getServerDetailService.execute(new GetServerDetailCommand(SERVER_ID, "mateo")))
        .isInstanceOf(ServerNotFoundException.class)
        .hasMessage("Server not found with id " + SERVER_ID);

    verifyNoInteractions(permissionVerifier);
  }

  private Server server() {
    Instant now = Instant.now();
    return new Server(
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
  }
}
