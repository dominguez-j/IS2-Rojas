package com.discordia.server.adapter.out.persistence.invitation;

import com.discordia.server.application.port.out.ServerInvitationRepositoryPort;
import com.discordia.server.domain.model.ServerInvitation;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Repository;

@Repository
@RequiredArgsConstructor
public class ServerInvitationRepositoryAdapter implements ServerInvitationRepositoryPort {
  private final ServerInvitationRepository repository;

  @Override
  public Optional<ServerInvitation> findByTokenHashForUpdate(String tokenHash) {
    return repository.findByTokenHash(tokenHash).map(this::toDomain);
  }

  @Override
  public Optional<ServerInvitation> findByIdAndServerIdForUpdate(UUID invitationId, UUID serverId) {
    return repository.findByInvitationIdAndServerId(invitationId, serverId).map(this::toDomain);
  }

  @Override
  public List<ServerInvitation> findAllByServerId(UUID serverId) {
    return repository.findAllByServerIdOrderByCreatedAtDesc(serverId).stream()
        .map(this::toDomain)
        .toList();
  }

  @Override
  public ServerInvitation save(ServerInvitation invitation) {
    return toDomain(repository.save(toEntity(invitation)));
  }

  private ServerInvitationEntity toEntity(ServerInvitation invitation) {
    return new ServerInvitationEntity(
        invitation.invitationId(),
        invitation.serverId(),
        invitation.tokenHash(),
        invitation.createdBy(),
        invitation.createdAt(),
        invitation.expiresAt(),
        invitation.maxUses(),
        invitation.useCount(),
        invitation.revokedAt());
  }

  private ServerInvitation toDomain(ServerInvitationEntity entity) {
    return new ServerInvitation(
        entity.getInvitationId(),
        entity.getServerId(),
        entity.getTokenHash(),
        entity.getCreatedBy(),
        entity.getCreatedAt(),
        entity.getExpiresAt(),
        entity.getMaxUses(),
        entity.getUseCount(),
        entity.getRevokedAt());
  }
}
