package com.discordia.server.application.usecase.category;

import com.discordia.server.application.command.category.GetCategoriesByServerCommand;
import com.discordia.server.application.port.in.category.GetCategoriesByServerUseCase;
import com.discordia.server.application.port.out.CategoryRepositoryPort;
import com.discordia.server.domain.model.Category;
import java.util.List;
import org.springframework.stereotype.Service;

@Service
public class GetCategoriesByServerService implements GetCategoriesByServerUseCase {

  private final CategoryRepositoryPort categoryRepositoryPort;

  public GetCategoriesByServerService(CategoryRepositoryPort categoryRepositoryPort) {
    this.categoryRepositoryPort = categoryRepositoryPort;
  }

  @Override
  public List<Category> execute(GetCategoriesByServerCommand command) {
    return categoryRepositoryPort.findByServerId(command.serverId());
  }
}
