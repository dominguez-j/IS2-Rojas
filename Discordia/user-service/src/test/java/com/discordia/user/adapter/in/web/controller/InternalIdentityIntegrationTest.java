package com.discordia.user.adapter.in.web.controller;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.discordia.user.adapter.out.persistence.UserEntity;
import com.discordia.user.adapter.out.persistence.UserIdentityRepository;
import com.discordia.user.adapter.out.persistence.UserRepository;
import com.discordia.user.adapter.out.persistence.repository.profile.UserProfileRepository;
import com.discordia.user.adapter.out.security.BCryptPasswordHasher;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.Instant;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

@SpringBootTest
@AutoConfigureMockMvc
class InternalIdentityIntegrationTest {

  private static final String INTERNAL_AUTHORIZATION =
      "Internal test-internal-identity-secret-change-me-32bytes";

  @Autowired private MockMvc mockMvc;

  private final ObjectMapper objectMapper = new ObjectMapper();

  @Autowired private UserRepository userRepository;

  @Autowired private UserProfileRepository userProfileRepository;

  @Autowired private UserIdentityRepository userIdentityRepository;

  @Autowired private BCryptPasswordHasher passwordHasher;

  @BeforeEach
  void setUp() {
    userIdentityRepository.deleteAll();
    userProfileRepository.deleteAll();
    userRepository.deleteAll();
    UserEntity user = new UserEntity();
    user.setEmail("test@example.com");
    user.setUsername("testuser");
    user.setPassword(passwordHasher.hash("Password123"));
    user.setCreatedAt(Instant.now());
    userRepository.save(user);
  }

  @Test
  void shouldAllowGatewayCredentialWhenCredentialsAreValid() throws Exception {
    mockMvc
        .perform(
            post("/internal/identity/verify")
                .header(HttpHeaders.AUTHORIZATION, INTERNAL_AUTHORIZATION)
                .contentType(MediaType.APPLICATION_JSON)
                .content(
                    objectMapper.writeValueAsString(
                        Map.of("identifier", "test@example.com", "password", "Password123"))))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.username").value("testuser"));
  }

  @Test
  void shouldReturn401WhenUserCredentialsAreInvalid() throws Exception {
    mockMvc
        .perform(
            post("/internal/identity/verify")
                .header(HttpHeaders.AUTHORIZATION, INTERNAL_AUTHORIZATION)
                .contentType(MediaType.APPLICATION_JSON)
                .content(
                    objectMapper.writeValueAsString(
                        Map.of("identifier", "test@example.com", "password", "WrongPass123"))))
        .andExpect(status().isUnauthorized())
        .andExpect(jsonPath("$.status").value(401))
        .andExpect(jsonPath("$.detail").value("invalid_credentials"));
  }

  @Test
  void shouldKeepOtherRoutesProtectedWithoutToken() throws Exception {
    mockMvc.perform(get("/api/v1/users/1")).andExpect(status().isUnauthorized());
  }

  @Test
  void shouldRejectMissingOrInvalidGatewayCredential() throws Exception {
    String body =
        objectMapper.writeValueAsString(
            Map.of("identifier", "test@example.com", "password", "Password123"));

    mockMvc
        .perform(
            post("/internal/identity/verify").contentType(MediaType.APPLICATION_JSON).content(body))
        .andExpect(status().isUnauthorized());
    mockMvc
        .perform(
            post("/internal/identity/verify")
                .header(HttpHeaders.AUTHORIZATION, "Internal invalid")
                .contentType(MediaType.APPLICATION_JSON)
                .content(body))
        .andExpect(status().isUnauthorized());
  }
}
