package com.discordia.server.application.usecase.category;

import com.discordia.server.application.command.category.UpdateCategoryCommand;
import com.discordia.server.application.port.in.category.UpdateCategoryUseCase;
import com.discordia.server.application.port.out.CategoryRepositoryPort;
import com.discordia.server.application.port.out.ModerationAuditLoggerPort;
import com.discordia.server.application.port.out.ServerRepositoryPort;
import com.discordia.server.application.usecase.authorization.ServerPermissionVerifier;
import com.discordia.server.domain.exception.category.CategoryAlreadyExistsException;
import com.discordia.server.domain.exception.category.CategoryNotFoundException;
import com.discordia.server.domain.exception.server.ServerNotFoundException;
import com.discordia.server.domain.model.Category;
import com.discordia.server.domain.model.ModerationAction;
import com.discordia.server.domain.model.ModerationAuditEntry;
import com.discordia.server.domain.model.Permission;
import com.discordia.server.domain.model.Server;
import java.time.Clock;
import java.util.ArrayList;
import java.util.List;
import org.springframework.stereotype.Service;

@Service
public class UpdateCategoryService implements UpdateCategoryUseCase {

  private final CategoryRepositoryPort categoryRepositoryPort;
  private final ServerRepositoryPort serverRepositoryPort;
  private final ServerPermissionVerifier permissionVerifier;
  private final ModerationAuditLoggerPort audit;
  private final Clock clock;

  public UpdateCategoryService(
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
  public Category execute(UpdateCategoryCommand command, String requesterUsername) {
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
        permissionVerifier.require(server, requesterUsername, Permission.MANAGE_CATEGORIES);

    Category updated =
        command.name() != null ? category.rename(command.name(), actorUsername) : category;

    if (command.name() != null
        && !updated.name().equalsIgnoreCase(category.name())
        && categoryRepositoryPort.existsByServerIdAndNameIgnoreCase(
            category.serverId(), updated.name())) {
      throw new CategoryAlreadyExistsException(
          "A category with name '" + updated.name() + "' already exists in this server.");
    }

    Category saved;
    if (command.position() == null) {
      saved = categoryRepositoryPort.save(updated);
    } else {
      saved = reorder(updated, command.position(), actorUsername);
    }

    // Audit log: actualización de categoría (nombre o posición).
    audit.log(
        ModerationAuditEntry.forCategoryAction(
            saved.serverId(),
            actorUsername,
            ModerationAction.CATEGORY_UPDATED,
            saved.categoryId(),
            saved.name(),
            clock.instant()));

    return saved;
  }

  private Category reorder(Category target, int requestedPosition, String actorUsername) {
    List<Category> siblings =
        new ArrayList<>(categoryRepositoryPort.findByServerId(target.serverId()));
    siblings.removeIf(category -> category.categoryId().equals(target.categoryId()));
    int index = Math.max(0, Math.min(requestedPosition, siblings.size()));
    siblings.add(index, target);

    Category result = target;
    for (int i = 0; i < siblings.size(); i++) {
      Category saved = categoryRepositoryPort.save(siblings.get(i).withPosition(i, actorUsername));
      if (saved.categoryId().equals(target.categoryId())) {
        result = saved;
      }
    }
    return result;
  }
}
