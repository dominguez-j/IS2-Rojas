package com.discordia.server.adapter.in.web.mapper;

import static org.assertj.core.api.Assertions.assertThat;

import com.discordia.server.adapter.in.web.dto.category.CategoryResponse;
import com.discordia.server.domain.model.Category;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

@SpringBootTest
class CategoryResponseMapperTest {

  @Autowired private CategoryResponseMapper mapper;

  private static final UUID CATEGORY_ID = UUID.fromString("00000000-0000-0000-0000-000000000010");
  private static final UUID SERVER_ID = UUID.fromString("00000000-0000-0000-0000-000000000100");

  @Test
  void shouldMapCategoryToResponse() {
    Instant now = Instant.now();
    Category category =
        new Category(CATEGORY_ID, SERVER_ID, "general", 2, now, "mateo", now, "mateo", null, null);

    CategoryResponse response = mapper.toResponse(category);

    assertThat(response.categoryId()).isEqualTo(CATEGORY_ID);
    assertThat(response.serverId()).isEqualTo(SERVER_ID);
    assertThat(response.name()).isEqualTo("general");
    assertThat(response.position()).isEqualTo(2);
  }
}
