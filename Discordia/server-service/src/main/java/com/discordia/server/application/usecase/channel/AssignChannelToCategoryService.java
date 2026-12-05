package com.discordia.server.application.usecase.channel;

import com.discordia.server.application.command.channel.AssignChannelToCategoryCommand;
import com.discordia.server.application.port.in.channel.AssignChannelToCategoryUseCase;
import com.discordia.server.application.port.out.CategoryRepositoryPort;
import com.discordia.server.application.port.out.ChannelRepositoryPort;
import com.discordia.server.application.port.out.ServerRepositoryPort;
import com.discordia.server.application.service.ChannelOrderingService;
import com.discordia.server.application.usecase.authorization.ServerPermissionVerifier;
import com.discordia.server.domain.exception.category.CategoryNotFoundException;
import com.discordia.server.domain.exception.category.CategoryServerMismatchException;
import com.discordia.server.domain.exception.channel.ChannelAlreadyExistsException;
import com.discordia.server.domain.exception.channel.ChannelNotFoundException;
import com.discordia.server.domain.exception.server.ServerNotFoundException;
import com.discordia.server.domain.model.Category;
import com.discordia.server.domain.model.Channel;
import com.discordia.server.domain.model.EffectivePermissions;
import com.discordia.server.domain.model.Permission;
import com.discordia.server.domain.model.Server;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import org.springframework.stereotype.Service;

@Service
public class AssignChannelToCategoryService implements AssignChannelToCategoryUseCase {

  private final ChannelRepositoryPort channelRepositoryPort;
  private final CategoryRepositoryPort categoryRepositoryPort;
  private final ServerRepositoryPort serverRepositoryPort;
  private final ChannelOrderingService channelOrderingService;
  private final ServerPermissionVerifier permissionVerifier;

  public AssignChannelToCategoryService(
      ChannelRepositoryPort channelRepositoryPort,
      CategoryRepositoryPort categoryRepositoryPort,
      ServerRepositoryPort serverRepositoryPort,
      ChannelOrderingService channelOrderingService,
      ServerPermissionVerifier permissionVerifier) {
    this.channelRepositoryPort = channelRepositoryPort;
    this.categoryRepositoryPort = categoryRepositoryPort;
    this.serverRepositoryPort = serverRepositoryPort;
    this.channelOrderingService = channelOrderingService;
    this.permissionVerifier = permissionVerifier;
  }

  @Override
  public Channel execute(AssignChannelToCategoryCommand command, String requesterUsername) {
    Channel channel =
        channelRepositoryPort
            .findById(command.channelId())
            .orElseThrow(
                () ->
                    new ChannelNotFoundException(
                        "Channel not found with id " + command.channelId()));

    Server server =
        serverRepositoryPort
            .findById(channel.serverId())
            .orElseThrow(
                () ->
                    new ServerNotFoundException("Server not found with id " + channel.serverId()));

    String actorUsername =
        permissionVerifier.require(server, requesterUsername, Permission.MANAGE_CHANNELS);
    EffectivePermissions serverPermissions =
        permissionVerifier.permissionsOf(server, actorUsername);

    UUID sourceCategoryId = channel.categoryId();
    UUID targetCategoryId = command.categoryId();

    if (targetCategoryId != null) {
      Category category =
          categoryRepositoryPort
              .findById(targetCategoryId)
              .filter(existing -> existing.deletedAt() == null)
              .orElseThrow(
                  () ->
                      new CategoryNotFoundException(
                          "Category not found with id " + targetCategoryId));
      if (!category.serverId().equals(channel.serverId())) {
        throw new CategoryServerMismatchException(
            "Category and channel must belong to the same server");
      }
    }

    boolean sameScope = Objects.equals(sourceCategoryId, targetCategoryId);
    if (sameScope && command.position() == null) {
      return channelRepositoryPort.save(
          withCategoryAndPosition(channel, targetCategoryId, channel.position(), actorUsername));
    }
    if (!sameScope && existsWithNameInScope(channel.name(), channel.serverId(), targetCategoryId)) {
      throw new ChannelAlreadyExistsException(
          "A channel with name '" + channel.name() + "' already exists in the target category.");
    }

    Channel moved =
        placeInScope(
            channel, targetCategoryId, command.position(), serverPermissions, actorUsername);
    if (!sameScope) {
      channelOrderingService.reindex(channel.serverId(), sourceCategoryId, actorUsername);
    }
    return moved;
  }

  private Channel placeInScope(
      Channel channel,
      UUID targetCategoryId,
      Integer requestedPosition,
      EffectivePermissions serverPermissions,
      String actorUsername) {
    List<Channel> siblings =
        new ArrayList<>(
            targetCategoryId == null
                ? channelRepositoryPort.findByServerIdAndCategoryIdIsNull(channel.serverId())
                : channelRepositoryPort.findByServerIdAndCategoryId(
                    channel.serverId(), targetCategoryId));
    siblings.removeIf(existing -> existing.channelId().equals(channel.channelId()));

    int index =
        channelOrderingService.insertionIndexForVisibleRank(
            serverPermissions, actorUsername, siblings, requestedPosition);

    Channel moved = withCategoryAndPosition(channel, targetCategoryId, index, actorUsername);
    siblings.add(index, moved);

    Channel result = moved;
    for (int i = 0; i < siblings.size(); i++) {
      Channel saved = channelRepositoryPort.save(withPosition(siblings.get(i), i, actorUsername));
      if (saved.channelId().equals(channel.channelId())) {
        result = saved;
      }
    }
    return result;
  }

  private boolean existsWithNameInScope(String name, UUID serverId, UUID categoryId) {
    return categoryId == null
        ? channelRepositoryPort.existsByNameAndServerIdAndCategoryIdIsNull(name, serverId)
        : channelRepositoryPort.existsByNameAndServerIdAndCategoryId(name, serverId, categoryId);
  }

  private Channel withCategoryAndPosition(
      Channel channel, UUID categoryId, int position, String actorUsername) {
    return new Channel(
        channel.channelId(),
        channel.serverId(),
        categoryId,
        position,
        channel.name(),
        channel.topic(),
        channel.type(),
        channel.createdAt(),
        channel.createdBy(),
        Instant.now(),
        actorUsername,
        channel.deletedAt(),
        channel.deletedBy());
  }

  private Channel withPosition(Channel channel, int position, String actorUsername) {
    return withCategoryAndPosition(channel, channel.categoryId(), position, actorUsername);
  }
}
