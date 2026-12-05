package com.discordia.user.adapter.in.web.controller;

import static com.discordia.user.TestUsernames.ALICE;
import static com.discordia.user.TestUsernames.BOB;
import static com.discordia.user.TestUsernames.TEST_USER;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.discordia.user.adapter.in.web.dto.PublicUserResponse;
import com.discordia.user.adapter.in.web.mapper.UserResponseMapper;
import com.discordia.user.adapter.in.web.service.UserModelService;
import com.discordia.user.application.service.UserApplicationService;
import com.discordia.user.domain.model.User;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

@WebMvcTest(UserController.class)
class PublicUserControllerTest {

  @Autowired private MockMvc mockMvc;

  @MockitoBean private UserApplicationService userApplicationService;

  @MockitoBean private UserModelService userModelService;

  @MockitoBean private UserResponseMapper userMapper;

  @Test
  void shouldReturnPublicUserWithoutEmail() throws Exception {
    User user =
        new User("test@example.com", TEST_USER, "Pass123", Instant.now(), null, null, null, null);
    PublicUserResponse response = new PublicUserResponse("testuser", user.createdAt());

    when(userApplicationService.getPublicUser(TEST_USER.value())).thenReturn(user);
    when(userMapper.toPublicResponse(any(User.class))).thenReturn(response);

    mockMvc
        .perform(get("/api/v1/users/{username}/profile", TEST_USER.value()))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.username").value("testuser"))
        .andExpect(jsonPath("$.email").doesNotExist());
  }

  @Test
  void shouldReturnBatchPublicUsers() throws Exception {
    User first = new User("a@example.com", ALICE, "Pass123", Instant.now(), null, null, null, null);
    User second = new User("b@example.com", BOB, "Pass123", Instant.now(), null, null, null, null);
    PublicUserResponse firstResponse = new PublicUserResponse("alice", first.createdAt());
    PublicUserResponse secondResponse = new PublicUserResponse("bob", second.createdAt());

    when(userApplicationService.getPublicUsers(List.of(ALICE.value(), BOB.value())))
        .thenReturn(List.of(first, second));
    when(userMapper.toPublicResponse(any(User.class))).thenReturn(firstResponse, secondResponse);

    mockMvc
        .perform(get("/api/v1/users/").param("usernames", ALICE.value(), BOB.value()))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$").isArray())
        .andExpect(jsonPath("$[0].username").value("alice"))
        .andExpect(jsonPath("$[1].username").value("bob"))
        .andExpect(jsonPath("$[0].email").doesNotExist());
  }
}
