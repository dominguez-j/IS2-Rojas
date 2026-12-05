package com.discordia.server.application.service;

import com.discordia.server.application.port.out.AdminServerQueryPort;
import com.discordia.server.application.result.AdminServerInvestigation;
import com.discordia.server.application.result.AdminServerPage;
import com.discordia.server.application.result.AdminUserInvestigation;
import com.discordia.server.application.usecase.server.DeleteServerService;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class AdminServerService {
  private final AdminServerQueryPort servers;
  private final DeleteServerService deleteServerService;

  public AdminServerService(AdminServerQueryPort servers, DeleteServerService deleteServerService) {
    this.servers = servers;
    this.deleteServerService = deleteServerService;
  }

  @Transactional(readOnly = true)
  public AdminServerPage search(String query, int page, int size) {
    return servers.search(query, page, size);
  }

  @Transactional(readOnly = true)
  public AdminUserInvestigation investigateUser(String username) {
    return servers.investigateUser(username);
  }

  @Transactional(readOnly = true)
  public AdminServerInvestigation investigateServer(UUID serverId) {
    return servers.investigateServer(serverId);
  }

  /** Baja solicitada por staff: mismo borrado lógico sincrónico y cleanup físico que el owner. */
  @Transactional
  public void delete(UUID serverId, String deletedBy) {
    deleteServerService.deleteAsStaff(serverId, deletedBy);
  }
}
