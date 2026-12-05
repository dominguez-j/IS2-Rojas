package com.discordia.server.application.service;

import com.discordia.server.application.command.server.UserServersMembershipQuery;
import com.discordia.server.application.port.in.server.ResolveUserServersMembershipUseCase;
import com.discordia.server.application.port.out.PushPermissionRevisionReader;
import com.discordia.server.application.result.server.UserServersMembershipResult;
import com.discordia.server.application.usecase.channel.ResolveChannelReadersService;
import com.discordia.server.domain.model.Username;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
@ConditionalOnProperty(prefix = "push-permissions", name = "v2-enabled", havingValue = "true")
public class PushPermissionSnapshots {
  private final PushPermissionRevisionReader revisionReader;
  private final ResolveChannelReadersService readers;
  private final ResolveUserServersMembershipUseCase memberships;

  public record Versioned<T>(long generation, long revision, T data) {}

  @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
  public Optional<Versioned<Optional<ResolveChannelReadersService.Page>>> readers(
      long requestedGeneration, UUID server, UUID channel, String cursor) {
    long generation = revisionReader.generation();
    if (generation != requestedGeneration) {
      return Optional.empty();
    }
    return Optional.of(
        new Versioned<>(
            generation,
            revisionReader.readersRevision(server),
            readers.execute(server, channel, cursor)));
  }

  @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
  public Optional<Versioned<List<UUID>>> memberships(
      long requestedGeneration, UUID requestId, Username username) {
    long generation = revisionReader.generation();
    if (generation != requestedGeneration) {
      return Optional.empty();
    }
    long revision = revisionReader.membershipsRevision(username.value());
    var snapshot =
        memberships.execute(
            new UserServersMembershipQuery(requestId, "notifications", username, Map.of()));
    if (snapshot instanceof UserServersMembershipResult.Resolved resolved) {
      return Optional.of(new Versioned<>(generation, revision, resolved.serverIds()));
    }
    return Optional.empty();
  }
}
