package com.discordia.server.adapter.out.persistence.invitation;

import jakarta.persistence.LockModeType;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;

public interface ServerInvitationRepository extends JpaRepository<ServerInvitationEntity, UUID> {
  @Lock(LockModeType.PESSIMISTIC_WRITE)
  Optional<ServerInvitationEntity> findByTokenHash(String tokenHash);

  @Lock(LockModeType.PESSIMISTIC_WRITE)
  Optional<ServerInvitationEntity> findByInvitationIdAndServerId(UUID invitationId, UUID serverId);

  List<ServerInvitationEntity> findAllByServerIdOrderByCreatedAtDesc(UUID serverId);
}
