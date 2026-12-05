package com.discordia.server.adapter.in.web.controller.category;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.discordia.server.adapter.in.web.controller.CategoryController;
import com.discordia.server.adapter.in.web.dto.category.CategoryResponse;
import com.discordia.server.adapter.in.web.mapper.CategoryResponseMapper;
import com.discordia.server.application.service.CategoryApplicationService;
import com.discordia.server.domain.model.Category;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

@WebMvcTest(CategoryController.class)
class GetCategoriesControllerTest {

  @Autowired private MockMvc mockMvc;

  @MockitoBean private CategoryApplicationService categoryApplicationService;

  @MockitoBean private CategoryResponseMapper categoryMapper;

  private static final UUID SERVER_ID = UUID.fromString("00000000-0000-0000-0000-000000000100");
  private static final UUID CATEGORY_ID = UUID.fromString("00000000-0000-0000-0000-000000000010");

  @Test
  void shouldReturnCategoriesOfServer() throws Exception {
    Instant now = Instant.now();
    Category category =
        new Category(CATEGORY_ID, SERVER_ID, "general", 0, now, "mateo", now, "mateo", null, null);
    CategoryResponse response =
        new CategoryResponse(CATEGORY_ID, SERVER_ID, "general", 0, now.toString());

    when(categoryApplicationService.getCategoriesByServer(eq(SERVER_ID)))
        .thenReturn(List.of(category));
    when(categoryMapper.toResponse(any(Category.class))).thenReturn(response);

    mockMvc
        .perform(get("/api/v1/servers/{serverId}/categories", SERVER_ID))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$[0].categoryId").value(CATEGORY_ID.toString()))
        .andExpect(jsonPath("$[0].name").value("general"));
  }
}
