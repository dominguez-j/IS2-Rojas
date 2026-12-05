package com.discordia.server.application.service;

import com.discordia.server.application.command.category.CreateCategoryCommand;
import com.discordia.server.application.command.category.DeleteCategoryCommand;
import com.discordia.server.application.command.category.GetCategoriesByServerCommand;
import com.discordia.server.application.command.category.GetServerChannelLayoutCommand;
import com.discordia.server.application.command.category.UpdateCategoryCommand;
import com.discordia.server.application.port.in.category.CreateCategoryUseCase;
import com.discordia.server.application.port.in.category.DeleteCategoryUseCase;
import com.discordia.server.application.port.in.category.GetCategoriesByServerUseCase;
import com.discordia.server.application.port.in.category.GetServerChannelLayoutUseCase;
import com.discordia.server.application.port.in.category.UpdateCategoryUseCase;
import com.discordia.server.application.result.category.ServerChannelLayout;
import com.discordia.server.domain.model.Category;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class CategoryApplicationService {

  private final CreateCategoryUseCase createCategoryUseCase;
  private final UpdateCategoryUseCase updateCategoryUseCase;
  private final DeleteCategoryUseCase deleteCategoryUseCase;
  private final GetCategoriesByServerUseCase getCategoriesByServerUseCase;
  private final GetServerChannelLayoutUseCase getServerChannelLayoutUseCase;

  public CategoryApplicationService(
      CreateCategoryUseCase createCategoryUseCase,
      UpdateCategoryUseCase updateCategoryUseCase,
      DeleteCategoryUseCase deleteCategoryUseCase,
      GetCategoriesByServerUseCase getCategoriesByServerUseCase,
      GetServerChannelLayoutUseCase getServerChannelLayoutUseCase) {
    this.createCategoryUseCase = createCategoryUseCase;
    this.updateCategoryUseCase = updateCategoryUseCase;
    this.deleteCategoryUseCase = deleteCategoryUseCase;
    this.getCategoriesByServerUseCase = getCategoriesByServerUseCase;
    this.getServerChannelLayoutUseCase = getServerChannelLayoutUseCase;
  }

  @Transactional
  public Category createCategory(UUID serverId, String name, String requesterUsername) {
    return createCategoryUseCase.execute(
        new CreateCategoryCommand(serverId, name), requesterUsername);
  }

  @Transactional
  public Category updateCategory(
      UUID categoryId, String name, Integer position, String requesterUsername) {
    return updateCategoryUseCase.execute(
        new UpdateCategoryCommand(categoryId, name, position), requesterUsername);
  }

  @Transactional
  public void deleteCategory(UUID categoryId, String requesterUsername) {
    deleteCategoryUseCase.execute(new DeleteCategoryCommand(categoryId, requesterUsername));
  }

  @Transactional(readOnly = true)
  public List<Category> getCategoriesByServer(UUID serverId) {
    return getCategoriesByServerUseCase.execute(new GetCategoriesByServerCommand(serverId));
  }

  @Transactional(readOnly = true)
  public ServerChannelLayout getServerChannelLayout(UUID serverId, String requesterUsername) {
    return getServerChannelLayoutUseCase.execute(
        new GetServerChannelLayoutCommand(serverId, requesterUsername));
  }
}
