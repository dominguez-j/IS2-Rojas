package com.discordia.server.application.port.out;

import com.discordia.server.application.result.AdminServerInvestigation;
import com.discordia.server.application.result.AdminServerPage;
import com.discordia.server.application.result.AdminUserInvestigation;
import java.util.UUID;

public interface AdminServerQueryPort {
  AdminServerPage search(String query, int page, int size);

  AdminUserInvestigation investigateUser(String username);

  AdminServerInvestigation investigateServer(UUID serverId);
}
