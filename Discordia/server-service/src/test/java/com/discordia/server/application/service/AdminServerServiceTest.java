package com.discordia.server.application.service;

import static org.mockito.Mockito.verify;

import com.discordia.server.application.port.out.AdminServerQueryPort;
import com.discordia.server.application.usecase.server.DeleteServerService;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;

class AdminServerServiceTest {
  private DeleteServerService deleteServerService;
  private AdminServerService service;

  @BeforeEach
  void setUp() {
    deleteServerService = Mockito.mock(DeleteServerService.class);
    service = new AdminServerService(Mockito.mock(AdminServerQueryPort.class), deleteServerService);
  }

  @Test
  void delegatesDeletionToTheSharedLifecycleWithStaffActor() {
    UUID serverId = UUID.randomUUID();

    service.delete(serverId, "operator");

    verify(deleteServerService).deleteAsStaff(serverId, "operator");
  }
}
