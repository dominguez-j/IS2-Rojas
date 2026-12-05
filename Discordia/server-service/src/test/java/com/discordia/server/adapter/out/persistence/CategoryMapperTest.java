package com.discordia.server.adapter.out.persistence;

import static org.assertj.core.api.Assertions.assertThat;

import com.discordia.server.adapter.out.persistence.category.CategoryEntity;
import com.discordia.server.adapter.out.persistence.category.CategoryMapper;
import com.discordia.server.domain.model.Category;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

@SpringBootTest
class CategoryMapperTest {

  @Autowired private CategoryMapper mapper;

  private static final UUID CATEGORY_ID = UUID.fromString("00000000-0000-0000-0000-000000000010");
  private static final UUID SERVER_ID = UUID.fromString("00000000-0000-0000-0000-000000000100");

  @Test
  void shouldMapCategoryToEntity() {
    Instant now = Instant.now();
    Category category =
        new Category(CATEGORY_ID, SERVER_ID, "general", 2, now, "mateo", now, "mateo", null, null);

    CategoryEntity entity = mapper.toEntity(category);

    assertThat(entity.getCategoryId()).isEqualTo(CATEGORY_ID);
    assertThat(entity.getServerId()).isEqualTo(SERVER_ID);
    assertThat(entity.getName()).isEqualTo("general");
    assertThat(entity.getPosition()).isEqualTo(2);
  }

  @Test
  void shouldMapEntityToCategory() {
    Instant now = Instant.now();
    CategoryEntity entity =
        new CategoryEntity(
            CATEGORY_ID, SERVER_ID, "general", 2, "mateo", now, "mateo", now, null, null);

    Category category = mapper.toDomain(entity);

    assertThat(category.categoryId()).isEqualTo(CATEGORY_ID);
    assertThat(category.serverId()).isEqualTo(SERVER_ID);
    assertThat(category.name()).isEqualTo("general");
    assertThat(category.position()).isEqualTo(2);
  }
}
