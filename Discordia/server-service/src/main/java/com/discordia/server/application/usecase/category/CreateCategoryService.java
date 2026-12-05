package com.discordia.server.application.usecase.category;

import com.discordia.server.application.command.category.CreateCategoryCommand;
import com.discordia.server.application.port.in.category.CreateCategoryUseCase;
import com.discordia.server.application.port.out.CategoryRepositoryPort;
import com.discordia.server.application.port.out.ModerationAuditLoggerPort;
import com.discordia.server.application.port.out.ServerRepositoryPort;
import com.discordia.server.application.usecase.authorization.ServerPermissionVerifier;
import com.discordia.server.domain.exception.category.CategoryAlreadyExistsException;
import com.discordia.server.domain.exception.server.ServerNotFoundException;
import com.discordia.server.domain.model.Category;
import com.discordia.server.domain.model.ModerationAction;
import com.discordia.server.domain.model.ModerationAuditEntry;
import com.discordia.server.domain.model.Permission;
import com.discordia.server.domain.model.Server;
import java.time.Clock;
import org.springframework.stereotype.Service;

@Service
public class CreateCategoryService implements CreateCategoryUseCase {

  private final CategoryRepositoryPort categoryRepositoryPort;
  private final ServerRepositoryPort serverRepositoryPort;
  private final ServerPermissionVerifier permissionVerifier;
  private final ModerationAuditLoggerPort audit;
  private final Clock clock;

  public CreateCategoryService(
      CategoryRepositoryPort categoryRepositoryPort,
      ServerRepositoryPort serverRepositoryPort,
      ServerPermissionVerifier permissionVerifier,
      ModerationAuditLoggerPort audit,
      Clock clock) {
    this.categoryRepositoryPort = categoryRepositoryPort;
    this.serverRepositoryPort = serverRepositoryPort;
    this.permissionVerifier = permissionVerifier;
    this.audit = audit;
    this.clock = clock;
  }

  @Override
  public Category execute(CreateCategoryCommand command, String requesterUsername) {
    Server server =
        serverRepositoryPort
            .findById(command.serverId())
            .orElseThrow(
                () ->
                    new ServerNotFoundException("Server not found with id " + command.serverId()));

    String actorUsername =
        permissionVerifier.require(server, requesterUsername, Permission.MANAGE_CATEGORIES);

    int position = categoryRepositoryPort.findMaxPositionByServerId(command.serverId()) + 1;
    Category category =
        Category.create(command.serverId(), command.name(), position, actorUsername);

    if (categoryRepositoryPort.existsByServerIdAndNameIgnoreCase(
        command.serverId(), category.name())) {
      throw new CategoryAlreadyExistsException(
          "A category with name '" + category.name() + "' already exists in this server.");
    }

    Category saved = categoryRepositoryPort.save(category);

    // Audit log: creación de categoría.
    audit.log(
        ModerationAuditEntry.forCategoryAction(
            saved.serverId(),
            actorUsername,
            ModerationAction.CATEGORY_CREATED,
            saved.categoryId(),
            saved.name(),
            clock.instant()));

    return saved;
  }
}
