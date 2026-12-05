package com.discordia.server.adapter.in.web.controller.category;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doNothing;
import static org.mockito.Mockito.doThrow;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.discordia.server.adapter.in.web.controller.CategoryController;
import com.discordia.server.adapter.in.web.mapper.CategoryResponseMapper;
import com.discordia.server.application.service.CategoryApplicationService;
import com.discordia.server.domain.exception.category.CategoryNotFoundException;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

@WebMvcTest(CategoryController.class)
class DeleteCategoryControllerTest {

  @Autowired private MockMvc mockMvc;

  @MockitoBean private CategoryApplicationService categoryApplicationService;

  @MockitoBean private CategoryResponseMapper categoryMapper;

  private static final UUID CATEGORY_ID = UUID.fromString("00000000-0000-0000-0000-000000000010");

  @Test
  void shouldReturn204WhenCategoryDeleted() throws Exception {
    doNothing().when(categoryApplicationService).deleteCategory(CATEGORY_ID, "mateo");

    mockMvc
        .perform(delete("/api/v1/servers/categories/{id}", CATEGORY_ID).principal(() -> "mateo"))
        .andExpect(status().isNoContent());
  }

  @Test
  void shouldReturn404WhenCategoryDoesNotExist() throws Exception {
    doThrow(new CategoryNotFoundException("Category not found"))
        .when(categoryApplicationService)
        .deleteCategory(any(), anyString());

    mockMvc
        .perform(delete("/api/v1/servers/categories/{id}", CATEGORY_ID).principal(() -> "mateo"))
        .andExpect(status().isNotFound())
        .andExpect(jsonPath("$.detail").value("Category not found"));
  }
}
