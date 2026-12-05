package com.discordia.server.adapter.out.persistence.category;

import com.discordia.server.application.port.out.CategoryRepositoryPort;
import com.discordia.server.domain.model.Category;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Component;

@Component
public class CategoryRepositoryAdapter implements CategoryRepositoryPort {

  private final CategoryRepository repository;
  private final CategoryMapper mapper;

  public CategoryRepositoryAdapter(CategoryRepository repository, CategoryMapper mapper) {
    this.repository = repository;
    this.mapper = mapper;
  }

  @Override
  public Category save(Category category) {
    CategoryEntity saved = repository.save(mapper.toEntity(category));
    return mapper.toDomain(saved);
  }

  @Override
  public Optional<Category> findById(UUID categoryId) {
    return repository.findByCategoryIdAndDeletedAtIsNull(categoryId).map(mapper::toDomain);
  }

  @Override
  public List<Category> findByServerId(UUID serverId) {
    return repository.findByServerIdAndDeletedAtIsNullOrderByPositionAsc(serverId).stream()
        .map(mapper::toDomain)
        .toList();
  }

  @Override
  public boolean existsByServerIdAndNameIgnoreCase(UUID serverId, String name) {
    return repository.existsByServerIdAndNameIgnoreCaseAndDeletedAtIsNull(serverId, name);
  }

  @Override
  public int findMaxPositionByServerId(UUID serverId) {
    return repository.findMaxPositionByServerId(serverId);
  }

  @Override
  public void softDeleteByServerId(UUID serverId, String updatedBy) {
    repository.softDeleteByServerId(serverId, updatedBy, Instant.now());
  }

  @Override
  public void deleteById(UUID categoryId) {
    repository.hardDeleteById(categoryId);
  }
}
