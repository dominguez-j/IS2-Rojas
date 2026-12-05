package com.discordia.user.adapter.in.web.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.discordia.user.adapter.out.persistence.UserEntity;
import com.discordia.user.adapter.out.persistence.UserIdentityRepository;
import com.discordia.user.adapter.out.persistence.UserRepository;
import com.discordia.user.adapter.out.persistence.repository.profile.UserProfileRepository;
import com.discordia.user.adapter.out.security.BCryptPasswordHasher;
import com.discordia.user.application.port.out.FederatedIdentityProviderPort;
import com.discordia.user.application.result.FederatedUserInfo;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.Instant;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

@SpringBootTest
@AutoConfigureMockMvc
class FederatedIdentityIntegrationTest {
  private static final String INTERNAL_AUTHORIZATION =
      "Internal test-internal-identity-secret-change-me-32bytes";

  @Autowired private MockMvc mockMvc;

  private final ObjectMapper objectMapper = new ObjectMapper();

  @Autowired private UserRepository userRepository;

  @Autowired private UserProfileRepository userProfileRepository;

  @Autowired private UserIdentityRepository userIdentityRepository;

  @Autowired private BCryptPasswordHasher passwordHasher;

  @MockitoBean private FederatedIdentityProviderPort federatedIdentityProviderPort;

  @BeforeEach
  void setUp() {
    userIdentityRepository.deleteAll();
    userProfileRepository.deleteAll();
    userRepository.deleteAll();
  }

  @Test
  void shouldCreateAccountWithProfileAndIdentityOnFirstFederatedLogin() throws Exception {
    when(federatedIdentityProviderPort.verify(any(), any()))
        .thenReturn(new FederatedUserInfo("google", "google-sub", "new@example.com", true));

    mockMvc
        .perform(
            post("/internal/identity/federated")
                .header(HttpHeaders.AUTHORIZATION, INTERNAL_AUTHORIZATION)
                .contentType(MediaType.APPLICATION_JSON)
                .content(
                    objectMapper.writeValueAsString(
                        Map.of("provider", "google", "idToken", "id-token"))))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.userId").doesNotExist())
        .andExpect(jsonPath("$.username").value("new"));

    assertThat(userRepository.findByEmailIgnoreCase("new@example.com")).isPresent();
    assertThat(userRepository.findByEmailIgnoreCase("new@example.com").orElseThrow().getPassword())
        .isNull();
    assertThat(userIdentityRepository.count()).isEqualTo(1);
    assertThat(userProfileRepository.count()).isEqualTo(1);
    assertThat(userIdentityRepository.findAll().getFirst().getUsername()).isEqualTo("new");

    mockMvc
        .perform(
            post("/internal/identity/federated")
                .header(HttpHeaders.AUTHORIZATION, INTERNAL_AUTHORIZATION)
                .contentType(MediaType.APPLICATION_JSON)
                .content(
                    objectMapper.writeValueAsString(
                        Map.of("provider", "google", "idToken", "id-token"))))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.username").value("new"))
        .andExpect(jsonPath("$.userId").doesNotExist());

    assertThat(userRepository.count()).isEqualTo(1);
    assertThat(userIdentityRepository.count()).isEqualTo(1);
    assertThat(userProfileRepository.count()).isEqualTo(1);
  }

  @Test
  void shouldLinkFederatedIdentityToExistingAccountWithSameEmail() throws Exception {
    UserEntity existing = new UserEntity();
    existing.setEmail("existing@example.com");
    existing.setUsername("existing");
    existing.setPassword(passwordHasher.hash("Password123"));
    existing.setCreatedAt(Instant.now());
    userRepository.save(existing);

    when(federatedIdentityProviderPort.verify(any(), any()))
        .thenReturn(new FederatedUserInfo("google", "google-sub", "existing@example.com", true));

    mockMvc
        .perform(
            post("/internal/identity/federated")
                .header(HttpHeaders.AUTHORIZATION, INTERNAL_AUTHORIZATION)
                .contentType(MediaType.APPLICATION_JSON)
                .content(
                    objectMapper.writeValueAsString(
                        Map.of("provider", "google", "idToken", "id-token"))))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.username").value("existing"));

    assertThat(userRepository.count()).isEqualTo(1);
    assertThat(userIdentityRepository.count()).isEqualTo(1);
  }

  @Test
  void shouldReturn422WhenRequestIsInvalid() throws Exception {
    mockMvc
        .perform(
            post("/internal/identity/federated")
                .header(HttpHeaders.AUTHORIZATION, INTERNAL_AUTHORIZATION)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(Map.of("provider", "", "idToken", ""))))
        .andExpect(status().isUnprocessableContent());
  }

  @ParameterizedTest
  @ValueSource(strings = {"", "Internal invalid"})
  void shouldRejectMissingOrInvalidGatewayCredential(String authorization) throws Exception {
    mockMvc
        .perform(
            post("/internal/identity/federated")
                .header(HttpHeaders.AUTHORIZATION, authorization)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"provider\":\"google\",\"idToken\":\"id-token\"}"))
        .andExpect(status().isUnauthorized());

    org.mockito.Mockito.verifyNoInteractions(federatedIdentityProviderPort);
    assertThat(userRepository.count()).isZero();
    assertThat(userIdentityRepository.count()).isZero();
  }
}
