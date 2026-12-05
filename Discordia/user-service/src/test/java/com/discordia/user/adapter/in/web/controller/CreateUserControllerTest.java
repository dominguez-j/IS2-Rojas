package com.discordia.user.adapter.in.web.controller;

import static com.discordia.user.TestUsernames.TEST_USER;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.discordia.user.adapter.in.web.dto.CreateUserRequest;
import com.discordia.user.adapter.in.web.dto.UserResponse;
import com.discordia.user.adapter.in.web.mapper.UserResponseMapper;
import com.discordia.user.adapter.in.web.service.UserModelService;
import com.discordia.user.application.service.UserApplicationService;
import com.discordia.user.domain.exception.UserAlreadyExistsException;
import com.discordia.user.domain.model.User;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.sql.SQLException;
import java.time.Instant;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

@WebMvcTest(UserController.class)
class CreateUserControllerTest {

  @Autowired private MockMvc mockMvc;

  private final ObjectMapper objectMapper = new ObjectMapper();

  @MockitoBean private UserApplicationService userApplicationService;
  @MockitoBean private UserModelService userModelService;
  @MockitoBean private UserResponseMapper userMapper;

  @Test
  void shouldReturn201WhenUserCreatedSuccessfully() throws Exception {
    CreateUserRequest request =
        new CreateUserRequest("test@example.com", "testuser", "Password123");
    User createdUser =
        new User(
            "test@example.com", TEST_USER, "Password123", Instant.now(), null, null, null, null);
    UserResponse responseDto = new UserResponse("testuser", "test@example.com", Instant.now());

    when(userApplicationService.createUser(any(), any(), any())).thenReturn(createdUser);
    when(userMapper.toResponse(any(User.class))).thenReturn(responseDto);

    mockMvc
        .perform(
            post("/api/v1/users/")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(request)))
        .andExpect(status().isCreated())
        .andExpect(jsonPath("$.email").value("test@example.com"))
        .andExpect(jsonPath("$.username").value("testuser"));
  }

  @Test
  void shouldReturn409WhenUserAlreadyExists() throws Exception {
    CreateUserRequest request =
        new CreateUserRequest("test@example.com", "testuser", "Password123");

    when(userApplicationService.createUser(any(), any(), any()))
        .thenThrow(new UserAlreadyExistsException("Email already in use"));

    mockMvc
        .perform(
            post("/api/v1/users/")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(request)))
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.detail").value("Email already in use"));
  }

  @Test
  void shouldReturn409WhenUniqueEmailConstraintIsViolated() throws Exception {
    CreateUserRequest request =
        new CreateUserRequest("test@example.com", "testuser", "Password123");

    when(userApplicationService.createUser(any(), any(), any()))
        .thenThrow(
            new DataIntegrityViolationException(
                "could not execute statement",
                new SQLException(
                    "duplicate key value violates unique constraint \"users_email_key\""
                        + " SQL statement:\ninsert into users (email,username) values (?,?)",
                    "23505")));

    mockMvc
        .perform(
            post("/api/v1/users/")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(request)))
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.detail").value("Email already in use"));
  }

  @Test
  void shouldReturn409WhenUniqueUsernameConstraintIsViolated() throws Exception {
    CreateUserRequest request =
        new CreateUserRequest("test@example.com", "testuser", "Password123");

    when(userApplicationService.createUser(any(), any(), any()))
        .thenThrow(
            new DataIntegrityViolationException(
                "could not execute statement",
                new SQLException(
                    "duplicate key value violates unique constraint \"users_username_key\""
                        + " SQL statement:\ninsert into users (email,username) values (?,?)",
                    "23505")));

    mockMvc
        .perform(
            post("/api/v1/users/")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(request)))
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.detail").value("Username already in use"));
  }

  @Test
  void shouldReturn500WhenDataIntegrityViolationIsNotUnique() throws Exception {
    CreateUserRequest request =
        new CreateUserRequest("test@example.com", "testuser", "Password123");

    when(userApplicationService.createUser(any(), any(), any()))
        .thenThrow(
            new DataIntegrityViolationException(
                "null value not allowed",
                new SQLException("NULL not allowed for column \"EMAIL\"", "23502")));

    mockMvc
        .perform(
            post("/api/v1/users/")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(request)))
        .andExpect(status().isInternalServerError());
  }

  @ParameterizedTest
  @ValueSource(
      strings = {
        "Abcde12", // 7 caracteres
        "abcdefg1", // sin mayúscula
        "ABCDEFG1", // sin minúscula
        "Abcdefgh", // sin número
        "        ", // solo espacios
        "Passw\u0000rd1" // carácter nulo
      })
  void shouldReturn422WhenPasswordIsInvalid(String password) throws Exception {
    createUser("test@example.com", "testuser", password)
        .andExpect(status().isUnprocessableContent());

    verify(userApplicationService, never()).createUser(any(), any(), any());
  }

  @Test
  void shouldEnforcePasswordMinimumAndMaximumLength() throws Exception {
    stubSuccessfulCreation();

    createUser("test@example.com", "testuser", "Abcde123").andExpect(status().isCreated());
    createUser("test@example.com", "testuser", "Aa1" + "x".repeat(61))
        .andExpect(status().isCreated());
    createUser("test@example.com", "testuser", "Aa1" + "x".repeat(62))
        .andExpect(status().isUnprocessableContent());
  }

  @Test
  void shouldReturn422WhenRequestIsInvalid() throws Exception {
    CreateUserRequest request = new CreateUserRequest("invalid-email", "testuser", "Password123");

    mockMvc
        .perform(
            post("/api/v1/users/")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(request)))
        .andExpect(status().isUnprocessableContent());
  }

  private ResultActions createUser(String email, String username, String password)
      throws Exception {
    return mockMvc.perform(
        post("/api/v1/users/")
            .contentType(MediaType.APPLICATION_JSON)
            .content(
                objectMapper.writeValueAsString(new CreateUserRequest(email, username, password))));
  }

  private void stubSuccessfulCreation() {
    User user =
        new User("test@example.com", TEST_USER, "hash", Instant.now(), null, null, null, null);
    when(userApplicationService.createUser(any(), any(), any())).thenReturn(user);
    when(userMapper.toResponse(any(User.class)))
        .thenReturn(new UserResponse("testuser", "test@example.com", Instant.now()));
  }
}
