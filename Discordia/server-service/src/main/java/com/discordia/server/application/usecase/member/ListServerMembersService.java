package com.discordia.server.application.usecase.member;

import com.discordia.server.application.command.member.ListServerMembersCommand;
import com.discordia.server.application.port.in.member.ListServerMembersUseCase;
import com.discordia.server.application.port.out.ServerMemberRepositoryPort;
import com.discordia.server.domain.model.ServerMember;
import java.util.List;
import org.springframework.stereotype.Service;

@Service
public class ListServerMembersService implements ListServerMembersUseCase {

  private final ServerMemberRepositoryPort serverMemberRepositoryPort;

  public ListServerMembersService(ServerMemberRepositoryPort serverMemberRepositoryPort) {
    this.serverMemberRepositoryPort = serverMemberRepositoryPort;
  }

  @Override
  public List<ServerMember> execute(ListServerMembersCommand command) {
    return serverMemberRepositoryPort.findByServerId(command.serverId());
  }
}
