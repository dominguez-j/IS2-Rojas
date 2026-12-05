package com.discordia.server.application.port.in.member;

import com.discordia.server.application.command.member.ListServerBansCommand;
import com.discordia.server.domain.model.ServerBan;
import java.util.List;

public interface ListServerBansUseCase {
  List<ServerBan> execute(ListServerBansCommand command, String requesterUsername);
}
