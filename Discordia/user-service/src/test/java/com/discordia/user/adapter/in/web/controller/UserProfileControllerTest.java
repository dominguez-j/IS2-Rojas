package com.discordia.user.adapter.in.web.controller;

import static com.discordia.user.TestIds.TWO;
import static com.discordia.user.TestUsernames.TEST_USER;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.discordia.user.adapter.in.web.dto.AvatarUploadResponse;
import com.discordia.user.adapter.in.web.dto.ProfileMetadataResponse;
import com.discordia.user.adapter.in.web.dto.UserProfileResponse;
import com.discordia.user.adapter.in.web.service.UserProfileModelService;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.http.MediaType;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

@WebMvcTest(UserProfileController.class)
class UserProfileControllerTest {
  @Autowired private MockMvc mockMvc;

  @MockitoBean private UserProfileModelService profileService;

  @AfterEach
  void clearAuthentication() {
    SecurityContextHolder.clearContext();
  }

  @Test
  void shouldReturnOwnerProfileIncludingEmail() throws Exception {
    authenticateAs(TEST_USER.value());
    when(profileService.getByUsername(any(), any()))
        .thenReturn(
            new UserProfileResponse(
                TWO,
                "testuser",
                "Test User",
                "About",
                "ONLINE",
                "",
                new ProfileMetadataResponse(Instant.now(), null, null),
                "owner@example.com",
                "MANUAL"));

    mockMvc
        .perform(
            get("/api/v1/users/profiles/{username}", "TestUser")
                .principal(
                    new UsernamePasswordAuthenticationToken(TEST_USER.value(), null, List.of())))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.username").value("testuser"))
        .andExpect(jsonPath("$.email").value("owner@example.com"));
  }

  @Test
  void shouldReturnMethodNotAllowedForUnsupportedMethod() throws Exception {
    authenticateAs(TEST_USER.value());
    mockMvc
        .perform(
            post("/api/v1/users/profiles/{username}", "testuser")
                .principal(
                    new UsernamePasswordAuthenticationToken(TEST_USER.value(), null, List.of())))
        .andExpect(status().isMethodNotAllowed());
  }

  @Test
  void shouldPatchMutableProfileFields() throws Exception {
    Instant updatedAt = Instant.parse("2026-09-30T12:00:00Z");
    authenticateAs(TEST_USER.value());
    when(profileService.update(any(), any(), any()))
        .thenReturn(
            new UserProfileResponse(
                TWO,
                "testuser",
                "New Alias",
                "New description",
                "IDLE",
                "",
                new ProfileMetadataResponse(updatedAt.minusSeconds(60), updatedAt, null),
                "owner@example.com",
                "MANUAL"));

    mockMvc
        .perform(
            patch("/api/v1/users/profiles/{username}", "testuser")
                .principal(
                    new UsernamePasswordAuthenticationToken(TEST_USER.value(), null, List.of()))
                .contentType(MediaType.APPLICATION_JSON)
                .content(
                    """
                    {"alias":"New Alias","description":"New description","state":"IDLE"}
                    """))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.username").value("testuser"))
        .andExpect(jsonPath("$.alias").value("New Alias"))
        .andExpect(jsonPath("$.description").value("New description"))
        .andExpect(jsonPath("$.state").value("IDLE"))
        .andExpect(jsonPath("$.metadata.updatedAt").value(updatedAt.toString()));
  }

  @Test
  void shouldRejectNullCharacterBeforeDelegatingPatch() throws Exception {
    authenticateAs(TEST_USER.value());

    mockMvc
        .perform(
            patch("/api/v1/users/profiles/{username}", "testuser")
                .principal(
                    new UsernamePasswordAuthenticationToken(TEST_USER.value(), null, List.of()))
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"alias\":\"New\\u0000Alias\"}"))
        .andExpect(status().isUnprocessableContent());

    verify(profileService, never()).update(any(), any(), any());
  }

  private void authenticateAs(String username) {
    var authentication = new UsernamePasswordAuthenticationToken(username, null, List.of());
    var context = SecurityContextHolder.createEmptyContext();
    context.setAuthentication(authentication);
    SecurityContextHolder.setContext(context);
  }

  @Test
  void shouldDelegateAvatarSigningAndReturn200() throws Exception {
    authenticateAs(TEST_USER.value());
    when(profileService.createAvatarUpload(any(), any(), any()))
        .thenReturn(
            new AvatarUploadResponse(
                UUID.randomUUID(),
                "PUT",
                "https://storage.googleapis.com/object",
                Instant.now().plusSeconds(300),
                Map.of("Content-Type", "image/png")));
    mockMvc
        .perform(
            post("/api/v1/users/profiles/testuser/avatar")
                .principal(
                    new UsernamePasswordAuthenticationToken(TEST_USER.value(), null, List.of()))
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"contentType\":\"image/png\"}"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.method").value("PUT"));
    verify(profileService).createAvatarUpload(any(), any(), any());
  }

  @Test
  void shouldRejectUnsupportedAvatarTypeBeforeDelegating() throws Exception {
    authenticateAs(TEST_USER.value());
    mockMvc
        .perform(
            post("/api/v1/users/profiles/testuser/avatar")
                .principal(
                    new UsernamePasswordAuthenticationToken(TEST_USER.value(), null, List.of()))
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"contentType\":\"image/svg+xml\"}"))
        .andExpect(status().isUnprocessableContent());
    verify(profileService, never()).createAvatarUpload(any(), any(), any());
  }
}
