package com.discordia.server.application.port.out;

import com.discordia.server.domain.model.ServerInvitation;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface ServerInvitationRepositoryPort {
  Optional<ServerInvitation> findByTokenHashForUpdate(String tokenHash);

  Optional<ServerInvitation> findByIdAndServerIdForUpdate(UUID invitationId, UUID serverId);

  List<ServerInvitation> findAllByServerId(UUID serverId);

  ServerInvitation save(ServerInvitation invitation);
}
