package com.discordia.server.application.usecase.category;

import com.discordia.server.application.command.category.DeleteCategoryCommand;
import com.discordia.server.application.port.in.category.DeleteCategoryUseCase;
import com.discordia.server.application.port.out.CategoryRepositoryPort;
import com.discordia.server.application.port.out.ChannelRepositoryPort;
import com.discordia.server.application.port.out.ModerationAuditLoggerPort;
import com.discordia.server.application.port.out.ServerRepositoryPort;
import com.discordia.server.application.service.ChannelOrderingService;
import com.discordia.server.application.usecase.authorization.ServerPermissionVerifier;
import com.discordia.server.domain.exception.category.CategoryNotFoundException;
import com.discordia.server.domain.exception.server.ServerNotFoundException;
import com.discordia.server.domain.model.Category;
import com.discordia.server.domain.model.ModerationAction;
import com.discordia.server.domain.model.ModerationAuditEntry;
import com.discordia.server.domain.model.Permission;
import com.discordia.server.domain.model.Server;
import java.time.Clock;
import org.springframework.stereotype.Service;

@Service
public class DeleteCategoryService implements DeleteCategoryUseCase {

  private final CategoryRepositoryPort categoryRepositoryPort;
  private final ChannelRepositoryPort channelRepositoryPort;
  private final ServerRepositoryPort serverRepositoryPort;
  private final ServerPermissionVerifier permissionVerifier;
  private final ChannelOrderingService channelOrderingService;
  private final ModerationAuditLoggerPort audit;
  private final Clock clock;

  public DeleteCategoryService(
      CategoryRepositoryPort categoryRepositoryPort,
      ChannelRepositoryPort channelRepositoryPort,
      ServerRepositoryPort serverRepositoryPort,
      ChannelOrderingService channelOrderingService,
      ServerPermissionVerifier permissionVerifier,
      ModerationAuditLoggerPort audit,
      Clock clock) {
    this.categoryRepositoryPort = categoryRepositoryPort;
    this.channelRepositoryPort = channelRepositoryPort;
    this.serverRepositoryPort = serverRepositoryPort;
    this.permissionVerifier = permissionVerifier;
    this.channelOrderingService = channelOrderingService;
    this.audit = audit;
    this.clock = clock;
  }

  @Override
  public void execute(DeleteCategoryCommand command) {
    Category category =
        categoryRepositoryPort
            .findById(command.categoryId())
            .filter(existing -> existing.deletedAt() == null)
            .orElseThrow(
                () ->
                    new CategoryNotFoundException(
                        "Category not found with id " + command.categoryId()));

    Server server =
        serverRepositoryPort
            .findById(category.serverId())
            .orElseThrow(
                () ->
                    new ServerNotFoundException("Server not found with id " + category.serverId()));

    String actorUsername =
        permissionVerifier.require(
            server, command.requesterUsername(), Permission.MANAGE_CATEGORIES);

    channelRepositoryPort.unassignCategory(category.categoryId(), actorUsername);
    channelOrderingService.reindex(category.serverId(), null, actorUsername);
    categoryRepositoryPort.deleteById(category.categoryId());

    // Audit log: eliminación de categoría.
    audit.log(
        ModerationAuditEntry.forCategoryAction(
            category.serverId(),
            actorUsername,
            ModerationAction.CATEGORY_DELETED,
            category.categoryId(),
            category.name(),
            clock.instant()));
  }
}
