package com.discordia.server.adapter.out.persistence.category;

import com.discordia.server.domain.model.Category;
import org.mapstruct.Mapper;

/** Traduce entre el modelo de dominio y la entidad JPA de categorías. */
@Mapper(componentModel = "spring")
public interface CategoryMapper {
  CategoryEntity toEntity(Category domain);

  Category toDomain(CategoryEntity entity);
}
