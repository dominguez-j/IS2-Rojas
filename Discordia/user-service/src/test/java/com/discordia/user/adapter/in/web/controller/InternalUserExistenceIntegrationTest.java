package com.discordia.user.adapter.in.web.controller;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.discordia.user.adapter.out.persistence.UserRepository;
import com.discordia.user.adapter.out.persistence.repository.profile.UserProfileRepository;
import com.discordia.user.application.service.UserApplicationService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpHeaders;
import org.springframework.test.web.servlet.MockMvc;

@SpringBootTest
@AutoConfigureMockMvc
class InternalUserExistenceIntegrationTest {

  private static final String INTERNAL_AUTHORIZATION =
      "Internal test-internal-service-secret-change-me-32bytes";

  @Autowired private MockMvc mockMvc;
  @Autowired private UserRepository userRepository;
  @Autowired private UserProfileRepository profileRepository;
  @Autowired private UserApplicationService userApplicationService;

  @BeforeEach
  void setUp() {
    profileRepository.deleteAll();
    userRepository.deleteAll();
    userApplicationService.createUser("exists@example.com", "testuser", "Password123");
  }

  @Test
  void shouldReturnTrueForAnExistingActiveUser() throws Exception {
    mockMvc
        .perform(
            get("/internal/users/TESTUSER/exists")
                .header(HttpHeaders.AUTHORIZATION, INTERNAL_AUTHORIZATION))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.exists").value(true));
  }

  @Test
  void shouldReturnFalseForAMissingUser() throws Exception {
    mockMvc
        .perform(
            get("/internal/users/missing/exists")
                .header(HttpHeaders.AUTHORIZATION, INTERNAL_AUTHORIZATION))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.exists").value(false));
  }

  @Test
  void shouldRejectMissingOrInvalidInternalCredential() throws Exception {
    mockMvc.perform(get("/internal/users/testuser/exists")).andExpect(status().isUnauthorized());

    mockMvc
        .perform(
            get("/internal/users/testuser/exists")
                .header(HttpHeaders.AUTHORIZATION, "Internal wrong-secret"))
        .andExpect(status().isUnauthorized());
  }

  @Test
  void returnsTheChosenPresenceStateOnlyToInternalCallers() throws Exception {
    mockMvc
        .perform(
            get("/internal/users/TESTUSER/presence-state")
                .header(HttpHeaders.AUTHORIZATION, INTERNAL_AUTHORIZATION))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.state").value("ONLINE"));

    mockMvc
        .perform(
            get("/internal/users/missing/presence-state")
                .header(HttpHeaders.AUTHORIZATION, INTERNAL_AUTHORIZATION))
        .andExpect(status().isNotFound());

    mockMvc
        .perform(get("/internal/users/testuser/presence-state"))
        .andExpect(status().isUnauthorized());
  }
}
