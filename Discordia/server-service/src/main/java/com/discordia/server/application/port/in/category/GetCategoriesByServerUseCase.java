package com.discordia.server.application.port.in.category;

import com.discordia.server.application.command.category.GetCategoriesByServerCommand;
import com.discordia.server.domain.model.Category;
import java.util.List;

public interface GetCategoriesByServerUseCase {
  List<Category> execute(GetCategoriesByServerCommand command);
}
