package com.discordia.user.adapter.in.web.controller;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import com.discordia.user.adapter.out.persistence.UserRepository;
import com.discordia.user.adapter.out.persistence.repository.avatar.AvatarUploadRepository;
import com.discordia.user.adapter.out.persistence.repository.avatar.AvatarValidationInboxRepository;
import com.discordia.user.adapter.out.persistence.repository.profile.UserProfileRepository;
import com.discordia.user.application.exception.SignedUrlUnavailableException;
import com.discordia.user.application.result.SignedUploadUrl;
import com.discordia.user.application.service.UserApplicationService;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

class AvatarUploadIntegrationTest extends AvatarIntegrationSupport {
  @Autowired private MockMvc mvc;
  @Autowired private UserRepository users;
  @Autowired private UserProfileRepository profiles;
  @Autowired private UserApplicationService userService;
  @Autowired private AvatarUploadRepository uploads;
  @Autowired private AvatarValidationInboxRepository inbox;

  @BeforeEach
  void setUp() {
    inbox.deleteAll();
    uploads.deleteAll();
    profiles.deleteAll();
    users.deleteAll();
    userService.createUser("avatar@example.com", "testuser", "Password123");
  }

  @Test
  void returnsUploadContractWithoutChangingProfile() throws Exception {
    UUID id = UUID.randomUUID();
    Instant expiration = Instant.now().plusSeconds(300);
    when(signedUrls.createAvatarUploadUrl(any(), any()))
        .thenReturn(
            new SignedUploadUrl(
                id,
                "https://storage.googleapis.com/test-pending/pending/" + id,
                expiration,
                Map.of(
                    "Content-Type",
                    "image/png",
                    "x-goog-content-length-range",
                    "1,5000000",
                    "x-goog-if-generation-match",
                    "0"),
                "discordia-test-pending",
                "pending/" + id));
    mvc.perform(
            post("/api/v1/users/profiles/TESTUSER/avatar")
                .with(jwt().jwt(j -> j.subject("testuser")))
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"contentType\":\"image/png\"}"))
        .andExpect(status().isOk())
        .andExpect(header().string("Cache-Control", "no-store"))
        .andExpect(jsonPath("$.uploadId").value(id.toString()))
        .andExpect(jsonPath("$.method").value("PUT"))
        .andExpect(jsonPath("$.expiresAt").value(expiration.toString()))
        .andExpect(jsonPath("$.headers['Content-Type']").value("image/png"))
        .andExpect(jsonPath("$.headers['x-goog-content-length-range']").value("1,5000000"));
    org.assertj.core.api.Assertions.assertThat(
            profiles
                .findByUsernameIgnoreCaseAndDeletedAtIsNull("testuser")
                .orElseThrow()
                .getUpdatedAt())
        .isNull();
  }

  @Test
  void rejectsOtherOwner() throws Exception {
    mvc.perform(
            post("/api/v1/users/profiles/testuser/avatar")
                .with(jwt().jwt(j -> j.subject("otheruser")))
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"contentType\":\"image/png\"}"))
        .andExpect(status().isForbidden());
    verifyNoInteractions(signedUrls);
  }

  @Test
  void requiresAuthentication() throws Exception {
    mvc.perform(
            post("/api/v1/users/profiles/testuser/avatar")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"contentType\":\"image/png\"}"))
        .andExpect(status().isUnauthorized());
    verifyNoInteractions(signedUrls);
  }

  @ParameterizedTest
  @ValueSource(
      strings = {
        "{}",
        "{\"contentType\":null}",
        "{\"contentType\":\"\"}",
        "{\"contentType\":\"image/svg+xml\"}",
        "{\"contentType\":\"image/png\\u0000\"}",
        "{\"contentType\":\"application/octet-stream\"}"
      })
  void rejectsInvalidInputBeforeSigning(String request) throws Exception {
    mvc.perform(
            post("/api/v1/users/profiles/testuser/avatar")
                .with(jwt().jwt(j -> j.subject("testuser")))
                .contentType(MediaType.APPLICATION_JSON)
                .content(request))
        .andExpect(status().isUnprocessableContent());
    verifyNoInteractions(signedUrls);
  }

  @Test
  void returnsNotFoundForMissingProfile() throws Exception {
    profiles.deleteAll();
    mvc.perform(
            post("/api/v1/users/profiles/testuser/avatar")
                .with(jwt().jwt(j -> j.subject("testuser")))
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"contentType\":\"image/png\"}"))
        .andExpect(status().isNotFound());
    verifyNoInteractions(signedUrls);
  }

  @Test
  void translatesProviderFailureTo503WithoutLeakingCause() throws Exception {
    when(signedUrls.createAvatarUploadUrl(any(), any()))
        .thenThrow(
            new SignedUrlUnavailableException(
                new IllegalStateException("sensitive provider detail")));
    mvc.perform(
            post("/api/v1/users/profiles/testuser/avatar")
                .with(jwt().jwt(j -> j.subject("testuser")))
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"contentType\":\"image/png\"}"))
        .andExpect(status().isServiceUnavailable())
        .andExpect(jsonPath("$.detail").value("Avatar upload signing is temporarily unavailable"));
  }
}
