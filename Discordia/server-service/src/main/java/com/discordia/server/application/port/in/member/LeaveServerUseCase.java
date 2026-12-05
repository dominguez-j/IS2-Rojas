package com.discordia.server.application.port.in.member;

import com.discordia.server.application.command.member.LeaveServerCommand;

public interface LeaveServerUseCase {
  void execute(LeaveServerCommand command);
}
