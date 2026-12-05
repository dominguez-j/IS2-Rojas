package com.discordia.server.application.port.in.server;

import com.discordia.server.application.command.server.UserServersMembershipQuery;
import com.discordia.server.application.result.server.UserServersMembershipResult;

public interface ResolveUserServersMembershipUseCase {
  UserServersMembershipResult execute(UserServersMembershipQuery query);
}
