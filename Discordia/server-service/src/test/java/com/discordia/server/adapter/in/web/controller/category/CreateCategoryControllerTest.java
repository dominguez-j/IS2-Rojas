package com.discordia.server.adapter.in.web.controller.category;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.discordia.server.adapter.in.web.controller.CategoryController;
import com.discordia.server.adapter.in.web.dto.category.CategoryResponse;
import com.discordia.server.adapter.in.web.dto.category.CreateCategoryRequest;
import com.discordia.server.adapter.in.web.mapper.CategoryResponseMapper;
import com.discordia.server.application.service.CategoryApplicationService;
import com.discordia.server.domain.exception.category.CategoryAlreadyExistsException;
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
class CreateCategoryControllerTest {

  @Autowired private MockMvc mockMvc;

  private final ObjectMapper objectMapper = new ObjectMapper();

  @MockitoBean private CategoryApplicationService categoryApplicationService;

  @MockitoBean private CategoryResponseMapper categoryMapper;

  private static final UUID SERVER_ID = UUID.fromString("00000000-0000-0000-0000-000000000100");
  private static final UUID CATEGORY_ID = UUID.fromString("00000000-0000-0000-0000-000000000010");

  @Test
  void shouldReturn201WhenCategoryCreated() throws Exception {
    CreateCategoryRequest request = new CreateCategoryRequest(SERVER_ID, "off-topic");
    Instant now = Instant.now();
    Category category =
        new Category(
            CATEGORY_ID, SERVER_ID, "off-topic", 0, now, "mateo", now, "mateo", null, null);
    CategoryResponse response =
        new CategoryResponse(CATEGORY_ID, SERVER_ID, "off-topic", 0, now.toString());

    when(categoryApplicationService.createCategory(any(), anyString(), anyString()))
        .thenReturn(category);
    when(categoryMapper.toResponse(any(Category.class))).thenReturn(response);

    mockMvc
        .perform(
            post("/api/v1/servers/categories")
                .principal(() -> "mateo")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(request)))
        .andExpect(status().isCreated())
        .andExpect(jsonPath("$.name").value("off-topic"))
        .andExpect(jsonPath("$.categoryId").value(CATEGORY_ID.toString()));
  }

  @Test
  void shouldReturn409WhenCategoryAlreadyExists() throws Exception {
    CreateCategoryRequest request = new CreateCategoryRequest(SERVER_ID, "off-topic");

    when(categoryApplicationService.createCategory(any(), anyString(), anyString()))
        .thenThrow(new CategoryAlreadyExistsException("Category already exists"));

    mockMvc
        .perform(
            post("/api/v1/servers/categories")
                .principal(() -> "mateo")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(request)))
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.detail").value("Category already exists"));
  }

  @Test
  void shouldReturn422WhenRequestIsInvalid() throws Exception {
    CreateCategoryRequest request = new CreateCategoryRequest(SERVER_ID, "");

    mockMvc
        .perform(
            post("/api/v1/servers/categories")
                .principal(() -> "mateo")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(request)))
        .andExpect(status().isUnprocessableContent());
  }

  @Test
  void shouldReturn422WhenServerIdIsMissing() throws Exception {
    CreateCategoryRequest request = new CreateCategoryRequest(null, "off-topic");

    mockMvc
        .perform(
            post("/api/v1/servers/categories")
                .principal(() -> "mateo")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(request)))
        .andExpect(status().isUnprocessableContent());
  }
}
