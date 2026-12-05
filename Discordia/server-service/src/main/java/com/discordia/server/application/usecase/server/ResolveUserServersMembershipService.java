package com.discordia.server.application.usecase.server;

import com.discordia.server.application.command.server.UserServersMembershipQuery;
import com.discordia.server.application.port.in.server.ResolveUserServersMembershipUseCase;
import com.discordia.server.application.port.out.ServerMemberRepositoryPort;
import com.discordia.server.application.result.server.UserServersMembershipResult;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class ResolveUserServersMembershipService implements ResolveUserServersMembershipUseCase {
  private final ServerMemberRepositoryPort members;

  @Override
  @Transactional(readOnly = true)
  public UserServersMembershipResult execute(UserServersMembershipQuery query) {
    return new UserServersMembershipResult.Resolved(
        query.username(),
        members.findActiveServerIdsByUsername(query.username().value()),
        query.context());
  }
}
