package com.discordia.server.application.usecase.member;

import com.discordia.server.application.command.member.LeaveServerCommand;
import com.discordia.server.application.event.AuthorizationChangeReason;
import com.discordia.server.application.port.in.member.LeaveServerUseCase;
import com.discordia.server.application.port.out.ServerMemberRepositoryPort;
import com.discordia.server.application.port.out.ServerRepositoryPort;
import com.discordia.server.application.service.AuthorizationChangeNotifier;
import com.discordia.server.domain.exception.member.MemberNotFoundException;
import com.discordia.server.domain.exception.member.OwnerCannotLeaveServerException;
import com.discordia.server.domain.exception.server.ServerNotFoundException;
import com.discordia.server.domain.model.Server;
import com.discordia.server.domain.model.Username;
import org.springframework.stereotype.Service;

/**
 * El usuario autenticado abandona un servidor: se borra su membresía y sus roles. El propietario no
 * puede salir; antes tiene que transferir la propiedad o eliminar el servidor.
 */
@Service
public class LeaveServerService implements LeaveServerUseCase {

  private final ServerRepositoryPort servers;
  private final ServerMemberRepositoryPort members;
  private final AuthorizationChangeNotifier notifier;

  public LeaveServerService(
      ServerRepositoryPort servers,
      ServerMemberRepositoryPort members,
      AuthorizationChangeNotifier notifier) {
    this.servers = servers;
    this.members = members;
    this.notifier = notifier;
  }

  @Override
  public void execute(LeaveServerCommand command) {
    Server server =
        servers
            .findById(command.serverId())
            .orElseThrow(
                () ->
                    new ServerNotFoundException("Server not found with id " + command.serverId()));

    String username = new Username(command.username()).value();

    if (server.ownerUsername().equals(username)) {
      throw new OwnerCannotLeaveServerException(
          "The server owner cannot leave the server; transfer ownership or delete it first");
    }

    if (!members.existsByServerIdAndUsername(server.serverId(), username)) {
      throw new MemberNotFoundException(
          "User " + username + " is not a member of server " + server.serverId());
    }

    members.delete(server.serverId(), username);
    notifier.userChanged(server.serverId(), username, AuthorizationChangeReason.MEMBER_LEFT);
  }
}
