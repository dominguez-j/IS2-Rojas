package com.discordia.server.application.usecase.server;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.when;

import com.discordia.server.application.command.server.GetServerCommand;
import com.discordia.server.application.port.out.ServerRepositoryPort;
import com.discordia.server.domain.exception.server.ServerNotFoundException;
import com.discordia.server.domain.model.Server;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class GetServerServiceTest {

  @Mock private ServerRepositoryPort serverRepositoryPort;

  @InjectMocks private GetServerService getServerService;

  private static final UUID SERVER_ID = UUID.fromString("00000000-0000-0000-0000-000000000001");
  private static final String OWNER_USERNAME = "owner-username";

  @Test
  void shouldReturnServerWhenFound() {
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

    when(serverRepositoryPort.findById(SERVER_ID)).thenReturn(Optional.of(server));

    Server result = getServerService.execute(new GetServerCommand(SERVER_ID));

    assertThat(result).isEqualTo(server);
  }

  @Test
  void shouldThrowNotFoundWhenServerMissing() {
    when(serverRepositoryPort.findById(SERVER_ID)).thenReturn(Optional.empty());

    assertThatThrownBy(() -> getServerService.execute(new GetServerCommand(SERVER_ID)))
        .isInstanceOf(ServerNotFoundException.class)
        .hasMessage("Server not found with id " + SERVER_ID);
  }
}
