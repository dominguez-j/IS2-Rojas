package com.discordia.user.adapter.in.web.controller;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.discordia.user.adapter.out.persistence.UserRepository;
import com.discordia.user.adapter.out.persistence.block.UserBlockRepository;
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
class UserBlockIntegrationTest {

  private static final String INTERNAL_AUTHORIZATION =
      "Internal test-internal-service-secret-change-me-32bytes";

  @Autowired private MockMvc mockMvc;
  @Autowired private UserRepository userRepository;
  @Autowired private UserProfileRepository profileRepository;
  @Autowired private UserBlockRepository blockRepository;
  @Autowired private UserApplicationService userApplicationService;

  @BeforeEach
  void setUp() {
    blockRepository.deleteAll();
    profileRepository.deleteAll();
    userRepository.deleteAll();
    userApplicationService.createUser("alice@example.com", "alice", "Password123");
    userApplicationService.createUser("bob@example.com", "bob", "Password123");
    userApplicationService.createUser("carol@example.com", "carol", "Password123");
  }

  @Test
  void blockingIsIdempotentAndAppearsInTheList() throws Exception {
    block("alice", "bob");
    block("alice", "bob");

    mockMvc
        .perform(get("/api/v1/users/me/blocks").with(jwt().jwt(jwt -> jwt.subject("alice"))))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.items.length()").value(1))
        .andExpect(jsonPath("$.items[0].username").value("bob"))
        .andExpect(jsonPath("$.items[0].createdAt").isNotEmpty());
  }

  @Test
  void policyIsBlockedInBothDirections() throws Exception {
    block("alice", "bob");

    assertPolicy("alice", "bob", true);
    assertPolicy("bob", "alice", true);
    assertPolicy("alice", "carol", false);
  }

  @Test
  void unblockingRestoresTheContactAndIsIdempotent() throws Exception {
    block("alice", "bob");
    unblock("alice", "bob");
    unblock("alice", "bob");

    assertPolicy("alice", "bob", false);
    assertPolicy("bob", "alice", false);
  }

  @Test
  void cannotBlockSelfOrAMissingUser() throws Exception {
    mockMvc
        .perform(
            put("/api/v1/users/me/blocks/{username}", "alice")
                .with(jwt().jwt(jwt -> jwt.subject("alice"))))
        .andExpect(status().isUnprocessableContent());

    mockMvc
        .perform(
            put("/api/v1/users/me/blocks/{username}", "missing")
                .with(jwt().jwt(jwt -> jwt.subject("alice"))))
        .andExpect(status().isNotFound());
  }

  @Test
  void internalPolicyRequiresTheInternalCredential() throws Exception {
    mockMvc
        .perform(
            get("/internal/users/dm-policy")
                .queryParam("sender", "alice")
                .queryParam("recipient", "bob"))
        .andExpect(status().isUnauthorized());
  }

  private void block(String blocker, String blocked) throws Exception {
    mockMvc
        .perform(
            put("/api/v1/users/me/blocks/{username}", blocked)
                .with(jwt().jwt(jwt -> jwt.subject(blocker))))
        .andExpect(status().isNoContent());
  }

  private void unblock(String blocker, String blocked) throws Exception {
    mockMvc
        .perform(
            delete("/api/v1/users/me/blocks/{username}", blocked)
                .with(jwt().jwt(jwt -> jwt.subject(blocker))))
        .andExpect(status().isNoContent());
  }

  private void assertPolicy(String sender, String recipient, boolean blocked) throws Exception {
    mockMvc
        .perform(
            get("/internal/users/dm-policy")
                .header(HttpHeaders.AUTHORIZATION, INTERNAL_AUTHORIZATION)
                .queryParam("sender", sender)
                .queryParam("recipient", recipient))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.recipientExists").value(true))
        .andExpect(jsonPath("$.blocked").value(blocked));
  }
}
