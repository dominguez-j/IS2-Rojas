package com.discordia.server.application.port.in.category;

import com.discordia.server.application.command.category.DeleteCategoryCommand;

public interface DeleteCategoryUseCase {
  void execute(DeleteCategoryCommand command);
}
