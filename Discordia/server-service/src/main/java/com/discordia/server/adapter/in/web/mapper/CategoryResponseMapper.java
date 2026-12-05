package com.discordia.server.adapter.in.web.mapper;

import com.discordia.server.adapter.in.web.dto.category.CategoryResponse;
import com.discordia.server.domain.model.Category;
import org.mapstruct.Mapper;

/** Traduce el modelo de dominio de categorías a los DTO de la API. */
@Mapper(componentModel = "spring")
public interface CategoryResponseMapper {
  CategoryResponse toResponse(Category domain);
}
