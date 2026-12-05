package com.discordia.user.adapter.in.web.controller;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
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
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

@SpringBootTest
@AutoConfigureMockMvc
class UserProfileIntegrationTest {
  @Autowired private MockMvc mockMvc;
  @Autowired private UserRepository userRepository;
  @Autowired private UserProfileRepository profileRepository;
  @Autowired private UserApplicationService userApplicationService;
  private String ownerUsername;

  @BeforeEach
  void setUp() {
    profileRepository.deleteAll();
    userRepository.deleteAll();
    ownerUsername =
        userApplicationService
            .createUser("owner@example.com", "testuser", "Password123")
            .username()
            .value();
  }

  @Test
  void shouldGetProfileAndExposeEmailOnlyToOwner() throws Exception {
    mockMvc
        .perform(
            get("/api/v1/users/profiles/{username}", "TESTUSER")
                .with(jwt().jwt(j -> j.subject(ownerUsername))))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.username").value("testuser"))
        .andExpect(jsonPath("$.email").value("owner@example.com"));

    mockMvc
        .perform(
            get("/api/v1/users/profiles/{username}", "testuser")
                .with(jwt().jwt(j -> j.subject("otheruser"))))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.email").doesNotExist());
  }

  @Test
  void shouldReturnNotFoundForMissingProfile() throws Exception {
    mockMvc
        .perform(
            get("/api/v1/users/profiles/{username}", "missing")
                .with(jwt().jwt(j -> j.subject(ownerUsername))))
        .andExpect(status().isNotFound())
        .andExpect(jsonPath("$.status").value(404))
        .andExpect(jsonPath("$.detail").value("Profile not found"));
  }

  @Test
  void shouldPatchAllMutableFieldsAndPreserveIdentity() throws Exception {
    var original =
        profileRepository.findByUsernameIgnoreCaseAndDeletedAtIsNull("testuser").orElseThrow();

    mockMvc
        .perform(
            patch("/api/v1/users/profiles/{username}", "TESTUSER")
                .with(jwt().jwt(j -> j.subject(ownerUsername)))
                .contentType(MediaType.APPLICATION_JSON)
                .content(
                    """
                    {"alias":"New Alias","description":"New description","state":"IDLE"}
                    """))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.profileId").value(original.getProfileId().toString()))
        .andExpect(jsonPath("$.username").value("testuser"))
        .andExpect(jsonPath("$.alias").value("New Alias"))
        .andExpect(jsonPath("$.description").value("New description"))
        .andExpect(jsonPath("$.state").value("IDLE"))
        .andExpect(jsonPath("$.metadata.updatedAt").isNotEmpty())
        .andExpect(jsonPath("$.email").value("owner@example.com"));
  }

  @Test
  void shouldRejectPatchFromAnotherUserAndKeepProfileUnchanged() throws Exception {
    mockMvc
        .perform(
            patch("/api/v1/users/profiles/{username}", "testuser")
                .with(jwt().jwt(j -> j.subject("otheruser")))
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"alias\":\"Forbidden Alias\"}"))
        .andExpect(status().isForbidden())
        .andExpect(jsonPath("$.status").value(403));

    var unchanged =
        profileRepository.findByUsernameIgnoreCaseAndDeletedAtIsNull("testuser").orElseThrow();
    org.assertj.core.api.Assertions.assertThat(unchanged.getAlias()).isEqualTo("testuser");
    org.assertj.core.api.Assertions.assertThat(unchanged.getUpdatedAt()).isNull();
  }

  @Test
  void automaticIdleIsVisibleOnlyToTheOwnerAndActivityUndoesIt() throws Exception {
    mockMvc
        .perform(
            patch("/api/v1/users/profiles/{username}", "testuser")
                .with(jwt().jwt(j -> j.subject(ownerUsername)))
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"state\":\"IDLE\",\"stateSource\":\"INACTIVITY\"}"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.state").value("IDLE"))
        .andExpect(jsonPath("$.stateSource").value("INACTIVITY"));

    mockMvc
        .perform(
            get("/api/v1/users/profiles/{username}", "testuser")
                .with(jwt().jwt(j -> j.subject("otheruser"))))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.state").value("IDLE"))
        .andExpect(jsonPath("$.stateSource").doesNotExist());

    mockMvc
        .perform(
            patch("/api/v1/users/profiles/{username}", "testuser")
                .with(jwt().jwt(j -> j.subject(ownerUsername)))
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"state\":\"ONLINE\",\"stateSource\":\"INACTIVITY\"}"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.state").value("ONLINE"))
        .andExpect(jsonPath("$.stateSource").value("MANUAL"));
  }

  @Test
  void rejectsAnInactivitySourceForAnotherState() throws Exception {
    mockMvc
        .perform(
            patch("/api/v1/users/profiles/{username}", "testuser")
                .with(jwt().jwt(j -> j.subject(ownerUsername)))
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"state\":\"HIDDEN\",\"stateSource\":\"INACTIVITY\"}"))
        .andExpect(status().isUnprocessableContent());
  }
}
