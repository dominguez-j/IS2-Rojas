package com.discordia.user.adapter.in.web.controller;

import static com.discordia.user.TestUsernames.MISSING;
import static com.discordia.user.TestUsernames.OTHER_USER;
import static com.discordia.user.TestUsernames.TEST_USER;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.discordia.user.adapter.in.web.dto.UpdateUserRequest;
import com.discordia.user.adapter.in.web.dto.UserResponse;
import com.discordia.user.adapter.in.web.mapper.UserResponseMapper;
import com.discordia.user.adapter.in.web.service.UserModelService;
import com.discordia.user.application.service.UserApplicationService;
import com.discordia.user.domain.exception.UserNotFoundException;
import com.discordia.user.domain.model.User;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.Instant;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

@WebMvcTest(UserController.class)
class UpdateUserControllerTest {

  @Autowired private MockMvc mockMvc;

  private final ObjectMapper objectMapper = new ObjectMapper();

  @MockitoBean private UserApplicationService userApplicationService;
  @MockitoBean private UserModelService userModelService;
  @MockitoBean private UserResponseMapper userMapper;

  @Test
  void shouldReturn201WhenUserUpdatedSuccessfully() throws Exception {
    UpdateUserRequest request = new UpdateUserRequest("updated@example.com");
    User updatedUser =
        new User(
            "updated@example.com", TEST_USER, "Password123", Instant.now(), null, null, null, null);
    UserResponse responseDto = new UserResponse("testuser", "updated@example.com", Instant.now());

    when(userApplicationService.updateUser(any(), any(), anyString())).thenReturn(updatedUser);
    when(userMapper.toResponse(any(User.class))).thenReturn(responseDto);

    mockMvc
        .perform(
            patch("/api/v1/users/{username}", TEST_USER.value())
                .principal(TEST_USER::value)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(request)))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.email").value("updated@example.com"))
        .andExpect(jsonPath("$.username").value("testuser"));
  }

  @Test
  void shouldReturn403WhenUpdatingAnotherUser() throws Exception {
    UpdateUserRequest request = new UpdateUserRequest("updated@example.com");

    when(userApplicationService.updateUser(any(), any(), anyString()))
        .thenThrow(
            new com.discordia.user.domain.exception.UserAccessDeniedException(
                "User is not the owner"));

    mockMvc
        .perform(
            patch("/api/v1/users/{username}", TEST_USER.value())
                .principal(OTHER_USER::value)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(request)))
        .andExpect(status().isForbidden());
  }

  @Test
  void shouldReturn404WhenUserNotFoundForUpdate() throws Exception {
    UpdateUserRequest request = new UpdateUserRequest("updated@example.com");

    when(userApplicationService.updateUser(any(), any(), anyString()))
        .thenThrow(new UserNotFoundException("User not found"));

    mockMvc
        .perform(
            patch("/api/v1/users/{username}", MISSING.value())
                .principal(MISSING::value)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(request)))
        .andExpect(status().isNotFound())
        .andExpect(jsonPath("$.title").value("Not Found"));
  }

  @Test
  void shouldReturn422WhenRequestIsInvalid() throws Exception {
    String invalidJson = "{\"email\":\"not-an-email\"}";

    mockMvc
        .perform(
            patch("/api/v1/users/{username}", TEST_USER.value())
                .principal(TEST_USER::value)
                .contentType(MediaType.APPLICATION_JSON)
                .content(invalidJson))
        .andExpect(status().isUnprocessableContent());
  }
}
