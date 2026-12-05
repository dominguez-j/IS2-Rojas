package com.discordia.server.application.usecase.channel;

import com.discordia.server.application.command.channel.CreateChannelCommand;
import com.discordia.server.application.port.in.channel.CreateChannelUseCase;
import com.discordia.server.application.port.out.CategoryRepositoryPort;
import com.discordia.server.application.port.out.ChannelRepositoryPort;
import com.discordia.server.application.port.out.ModerationAuditLoggerPort;
import com.discordia.server.application.port.out.ServerRepositoryPort;
import com.discordia.server.application.usecase.authorization.ServerPermissionVerifier;
import com.discordia.server.domain.exception.category.CategoryNotFoundException;
import com.discordia.server.domain.exception.category.CategoryServerMismatchException;
import com.discordia.server.domain.exception.channel.ChannelAlreadyExistsException;
import com.discordia.server.domain.exception.server.ServerNotFoundException;
import com.discordia.server.domain.model.Category;
import com.discordia.server.domain.model.Channel;
import com.discordia.server.domain.model.ModerationAction;
import com.discordia.server.domain.model.ModerationAuditEntry;
import com.discordia.server.domain.model.Permission;
import com.discordia.server.domain.model.Server;
import java.time.Instant;
import java.util.UUID;
import org.springframework.stereotype.Service;

@Service
public class CreateChannelService implements CreateChannelUseCase {

  private final ChannelRepositoryPort channelRepositoryPort;
  private final CategoryRepositoryPort categoryRepositoryPort;
  private final ServerRepositoryPort serverRepositoryPort;
  private final ServerPermissionVerifier permissionVerifier;
  private final ModerationAuditLoggerPort audit;

  public CreateChannelService(
      ChannelRepositoryPort channelRepositoryPort,
      CategoryRepositoryPort categoryRepositoryPort,
      ServerRepositoryPort serverRepositoryPort,
      ServerPermissionVerifier permissionVerifier,
      ModerationAuditLoggerPort audit) {
    this.channelRepositoryPort = channelRepositoryPort;
    this.categoryRepositoryPort = categoryRepositoryPort;
    this.serverRepositoryPort = serverRepositoryPort;
    this.permissionVerifier = permissionVerifier;
    this.audit = audit;
  }

  @Override
  public Channel execute(CreateChannelCommand command, String requesterUsername) {
    Server server =
        serverRepositoryPort
            .findById(command.serverId())
            .orElseThrow(
                () ->
                    new ServerNotFoundException("Server not found with id " + command.serverId()));

    String actorUsername =
        permissionVerifier.require(server, requesterUsername, Permission.MANAGE_CHANNELS);

    UUID categoryId = command.categoryId();
    if (categoryId != null) {
      Category category =
          categoryRepositoryPort
              .findById(categoryId)
              .filter(existing -> existing.deletedAt() == null)
              .orElseThrow(
                  () -> new CategoryNotFoundException("Category not found with id " + categoryId));
      if (!category.serverId().equals(command.serverId())) {
        throw new CategoryServerMismatchException(
            "Category and channel must belong to the same server");
      }
    }

    boolean exists =
        categoryId == null
            ? channelRepositoryPort.existsByNameAndServerIdAndCategoryIdIsNull(
                command.name(), command.serverId())
            : channelRepositoryPort.existsByNameAndServerIdAndCategoryId(
                command.name(), command.serverId(), categoryId);

    if (exists) {
      throw new ChannelAlreadyExistsException(
          "A channel with name '" + command.name() + "' already exists in this scope.");
    }

    Instant now = Instant.now();

    int position =
        (categoryId == null
                ? channelRepositoryPort.findMaxPositionByServerIdAndCategoryIdIsNull(
                    command.serverId())
                : channelRepositoryPort.findMaxPositionByServerIdAndCategoryId(
                    command.serverId(), categoryId))
            + 1;

    Channel newChannel =
        new Channel(
            null,
            command.serverId(),
            categoryId,
            position,
            command.name(),
            null,
            command.type(),
            now,
            actorUsername,
            now,
            actorUsername,
            null,
            null);

    Channel saved = channelRepositoryPort.save(newChannel);

    // Audit log
    audit.log(
        ModerationAuditEntry.forChannelAction(
            command.serverId(),
            actorUsername,
            ModerationAction.CHANNEL_CREATED,
            saved.channelId(),
            saved.name(),
            Instant.now()));

    return saved;
  }
}
