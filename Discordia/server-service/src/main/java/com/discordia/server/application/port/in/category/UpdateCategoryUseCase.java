package com.discordia.server.application.port.in.category;

import com.discordia.server.application.command.category.UpdateCategoryCommand;
import com.discordia.server.domain.model.Category;

public interface UpdateCategoryUseCase {
  Category execute(UpdateCategoryCommand command, String requesterUsername);
}
