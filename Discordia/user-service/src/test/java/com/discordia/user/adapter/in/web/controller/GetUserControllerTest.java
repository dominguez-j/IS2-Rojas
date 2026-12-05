package com.discordia.user.adapter.in.web.controller;

import static com.discordia.user.TestUsernames.MISSING;
import static com.discordia.user.TestUsernames.OTHER_USER;
import static com.discordia.user.TestUsernames.TEST_USER;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.discordia.user.adapter.in.web.dto.UserResponse;
import com.discordia.user.adapter.in.web.mapper.UserResponseMapper;
import com.discordia.user.adapter.in.web.service.UserModelService;
import com.discordia.user.application.service.UserApplicationService;
import com.discordia.user.domain.exception.InvalidUsernameException;
import com.discordia.user.domain.exception.UserNotFoundException;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

@WebMvcTest(UserController.class)
class GetUserControllerTest {

  @Autowired private MockMvc mockMvc;

  @MockitoBean private UserApplicationService userApplicationService;
  @MockitoBean private UserModelService userModelService;
  @MockitoBean private UserResponseMapper userMapper;

  private static UsernamePasswordAuthenticationToken asUser(String username) {
    return new UsernamePasswordAuthenticationToken(username, null, List.of());
  }

  private static void authenticateAs(String username) {
    var context = SecurityContextHolder.createEmptyContext();
    context.setAuthentication(asUser(username));
    SecurityContextHolder.setContext(context);
  }

  @AfterEach
  void clearAuthentication() {
    SecurityContextHolder.clearContext();
  }

  @Test
  void shouldReturn200WhenOwnerRequestsOwnUser() throws Exception {
    UserResponse responseDto =
        new UserResponse("testuser", "test@example.com", java.time.Instant.now());
    when(userModelService.getByUsername(any(), any())).thenReturn(responseDto);
    authenticateAs(TEST_USER.value());

    mockMvc
        .perform(get("/api/v1/users/{username}", TEST_USER.value()))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.email").value("test@example.com"))
        .andExpect(jsonPath("$.username").value("testuser"))
        .andExpect(jsonPath("$.password").doesNotExist());
  }

  @Test
  void shouldReturn403WhenRequesterIsNotOwner() throws Exception {
    authenticateAs(OTHER_USER.value());
    when(userModelService.getByUsername(any(), any()))
        .thenThrow(
            new com.discordia.user.domain.exception.UserAccessDeniedException(
                "User is not the owner"));

    mockMvc
        .perform(get("/api/v1/users/{username}", TEST_USER.value()))
        .andExpect(status().isForbidden());
  }

  @Test
  void shouldReturn422WhenUsernameIsInvalid() throws Exception {
    when(userModelService.getByUsername(any(), any()))
        .thenThrow(new InvalidUsernameException("ab"));
    authenticateAs(TEST_USER.value());
    mockMvc
        .perform(get("/api/v1/users/ab"))
        .andExpect(status().isUnprocessableContent())
        .andExpect(
            jsonPath("$.detail")
                .value("Invalid username (ab). Username must be between 3 and 22 characters"));
  }

  @Test
  void shouldReturn404WhenUserDoesNotExist() throws Exception {
    when(userModelService.getByUsername(any(), any()))
        .thenThrow(new UserNotFoundException("User not found or deleted"));
    authenticateAs(MISSING.value());

    mockMvc
        .perform(get("/api/v1/users/{username}", MISSING.value()))
        .andExpect(status().isNotFound())
        .andExpect(jsonPath("$.title").value("Not Found"))
        .andExpect(jsonPath("$.status").value(404))
        .andExpect(jsonPath("$.detail").value("User not found or deleted"));
  }

  @Test
  void shouldReturn405WhenMethodNotSupported() throws Exception {
    mockMvc
        .perform(put("/api/v1/users/{username}", TEST_USER.value()).principal(TEST_USER::value))
        .andExpect(status().isMethodNotAllowed());
  }
}
