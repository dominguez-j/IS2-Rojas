package com.discordia.user.adapter.in.web.controller;

import static com.discordia.user.TestIds.MISSING;
import static com.discordia.user.TestIds.ONE;
import static com.discordia.user.TestIds.TWO;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doNothing;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.discordia.user.adapter.in.web.mapper.UserResponseMapper;
import com.discordia.user.adapter.in.web.service.UserModelService;
import com.discordia.user.application.service.UserApplicationService;
import com.discordia.user.domain.exception.UserNotFoundException;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

@WebMvcTest(UserController.class)
class DeleteUserControllerTest {

  @Autowired private MockMvc mockMvc;

  @MockitoBean private UserApplicationService userApplicationService;
  @MockitoBean private UserModelService userModelService;
  @MockitoBean private UserResponseMapper userMapper;

  @Test
  void shouldReturn204WhenUserDeletedSuccessfully() throws Exception {
    doNothing().when(userApplicationService).deleteUser(any(), anyString());

    mockMvc
        .perform(delete("/api/v1/users/{id}", ONE).principal(ONE::toString))
        .andExpect(status().isNoContent());

    verify(userApplicationService).deleteUser(any(), anyString());
  }

  @Test
  void shouldReturn403WhenDeletingAnotherUser() throws Exception {
    doThrow(new org.springframework.security.access.AccessDeniedException("Access denied"))
        .when(userApplicationService)
        .deleteUser(any(), anyString());

    mockMvc
        .perform(delete("/api/v1/users/{id}", ONE).principal(TWO::toString))
        .andExpect(status().isForbidden());
  }

  @Test
  void shouldReturn404WhenUserNotFoundForDeletion() throws Exception {
    doThrow(new UserNotFoundException("User not found"))
        .when(userApplicationService)
        .deleteUser(any(), anyString());

    mockMvc
        .perform(delete("/api/v1/users/{id}", MISSING).principal(MISSING::toString))
        .andExpect(status().isNotFound());
  }
}
