package com.discordia.server.adapter.in.web.controller.category;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.discordia.server.adapter.in.web.controller.CategoryController;
import com.discordia.server.adapter.in.web.dto.category.CategoryResponse;
import com.discordia.server.adapter.in.web.dto.category.UpdateCategoryRequest;
import com.discordia.server.adapter.in.web.mapper.CategoryResponseMapper;
import com.discordia.server.application.service.CategoryApplicationService;
import com.discordia.server.domain.exception.server.ServerAccessDeniedException;
import com.discordia.server.domain.model.Category;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

@WebMvcTest(CategoryController.class)
class UpdateCategoryControllerTest {

  @Autowired private MockMvc mockMvc;

  private final ObjectMapper objectMapper = new ObjectMapper();

  @MockitoBean private CategoryApplicationService categoryApplicationService;

  @MockitoBean private CategoryResponseMapper categoryMapper;

  private static final UUID SERVER_ID = UUID.fromString("00000000-0000-0000-0000-000000000100");
  private static final UUID CATEGORY_ID = UUID.fromString("00000000-0000-0000-0000-000000000010");

  @Test
  void shouldReturn200WhenCategoryUpdated() throws Exception {
    UpdateCategoryRequest request = new UpdateCategoryRequest("off-topic", 1);
    Instant now = Instant.now();
    Category category =
        new Category(
            CATEGORY_ID, SERVER_ID, "off-topic", 1, now, "mateo", now, "mateo", null, null);
    CategoryResponse response =
        new CategoryResponse(CATEGORY_ID, SERVER_ID, "off-topic", 1, now.toString());

    when(categoryApplicationService.updateCategory(
            eq(CATEGORY_ID), anyString(), eq(1), anyString()))
        .thenReturn(category);
    when(categoryMapper.toResponse(any(Category.class))).thenReturn(response);

    mockMvc
        .perform(
            patch("/api/v1/servers/categories/{id}", CATEGORY_ID)
                .principal(() -> "mateo")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(request)))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.name").value("off-topic"))
        .andExpect(jsonPath("$.position").value(1));
  }

  @Test
  void shouldReturn403WhenNotOwner() throws Exception {
    UpdateCategoryRequest request = new UpdateCategoryRequest("off-topic", null);

    when(categoryApplicationService.updateCategory(any(), any(), any(), anyString()))
        .thenThrow(new ServerAccessDeniedException("Only the server owner can manage categories"));

    mockMvc
        .perform(
            patch("/api/v1/servers/categories/{id}", CATEGORY_ID)
                .principal(() -> "other")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(request)))
        .andExpect(status().isForbidden());
  }
}
