package com.discordia.server.application.port.in.category;

import com.discordia.server.application.command.category.CreateCategoryCommand;
import com.discordia.server.domain.model.Category;

public interface CreateCategoryUseCase {
  Category execute(CreateCategoryCommand command, String requesterUsername);
}
