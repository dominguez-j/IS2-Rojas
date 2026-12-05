package com.discordia.server.domain.model;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.discordia.server.domain.exception.category.CategoryNameInvalidException;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class CategoryTest {

  private static final UUID SERVER_ID = UUID.fromString("00000000-0000-0000-0000-000000000100");

  @Test
  void shouldCreateCategoryTrimmingName() {
    Category category = Category.create(SERVER_ID, "  general  ", 3, "mateo");

    assertThat(category.categoryId()).isNull();
    assertThat(category.serverId()).isEqualTo(SERVER_ID);
    assertThat(category.name()).isEqualTo("general");
    assertThat(category.position()).isEqualTo(3);
    assertThat(category.createdBy()).isEqualTo("mateo");
    assertThat(category.updatedBy()).isEqualTo("mateo");
    assertThat(category.deletedAt()).isNull();
  }

  @Test
  void shouldRejectBlankName() {
    assertThatThrownBy(() -> Category.create(SERVER_ID, "   ", 0, "mateo"))
        .isInstanceOf(CategoryNameInvalidException.class);
  }

  @Test
  void shouldRenameCategory() {
    Category category = Category.create(SERVER_ID, "general", 0, "mateo");

    Category renamed = category.rename("off-topic", "mateo");

    assertThat(renamed.name()).isEqualTo("off-topic");
    assertThat(renamed.position()).isZero();
  }

  @Test
  void shouldChangePosition() {
    Category category = Category.create(SERVER_ID, "general", 0, "mateo");

    Category moved = category.withPosition(5, "mateo");

    assertThat(moved.position()).isEqualTo(5);
  }
}
