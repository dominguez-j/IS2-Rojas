package com.discordia.server.application.usecase.channel;

import com.discordia.server.application.port.out.ChannelRepositoryPort;
import com.discordia.server.application.port.out.ServerMemberRepositoryPort;
import com.discordia.server.application.port.out.ServerRepositoryPort;
import com.discordia.server.application.usecase.authorization.ChannelPermissionResolver;
import com.discordia.server.application.usecase.authorization.ServerPermissionVerifier;
import com.discordia.server.domain.model.Channel.ChannelType;
import com.discordia.server.domain.model.Permission;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class ResolveChannelReadersService {
  private static final int PAGE_SIZE = 100;
  private final ServerRepositoryPort servers;
  private final ChannelRepositoryPort channels;
  private final ServerMemberRepositoryPort members;
  private final ServerPermissionVerifier serverPermissions;
  private final ChannelPermissionResolver channelPermissions;

  public record Page(List<String> usernames, String nextCursor) {}

  @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
  public Optional<Page> execute(UUID serverId, UUID channelId, String cursor) {
    var channel = channels.findById(channelId).orElse(null);
    if (channel == null
        || !channel.serverId().equals(serverId)
        || channel.type() != ChannelType.TEXT) {
      return Optional.empty();
    }
    var server = servers.findById(serverId).orElse(null);
    if (server == null) return Optional.empty();

    var candidates = members.findUsernamesAfter(serverId, cursor, PAGE_SIZE + 1);
    var scanned = candidates.subList(0, Math.min(PAGE_SIZE, candidates.size()));
    var readers =
        scanned.stream()
            .filter(
                username ->
                    channelPermissions
                        .resolve(
                            channel, serverPermissions.permissionsOf(server, username), username)
                        .grants(Permission.VIEW_CHANNELS))
            .toList();
    var nextCursor = candidates.size() > PAGE_SIZE ? scanned.getLast() : null;
    return Optional.of(new Page(readers, nextCursor));
  }
}
