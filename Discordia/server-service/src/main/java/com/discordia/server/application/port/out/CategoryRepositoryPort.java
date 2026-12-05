package com.discordia.server.application.port.out;

import com.discordia.server.domain.model.Category;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface CategoryRepositoryPort {
  Category save(Category category);

  Optional<Category> findById(UUID categoryId);

  List<Category> findByServerId(UUID serverId);

  boolean existsByServerIdAndNameIgnoreCase(UUID serverId, String name);

  int findMaxPositionByServerId(UUID serverId);

  void softDeleteByServerId(UUID serverId, String updatedBy);

  void deleteById(UUID categoryId);
}
