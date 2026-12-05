package com.discordia.user.adapter.in.web.controller;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import com.discordia.user.adapter.out.persistence.UserRepository;
import com.discordia.user.adapter.out.persistence.repository.avatar.*;
import com.discordia.user.adapter.out.persistence.repository.profile.UserProfileRepository;
import com.discordia.user.application.command.processavatarvalidation.*;
import com.discordia.user.application.result.*;
import com.discordia.user.application.service.UserApplicationService;
import com.discordia.user.domain.model.valueObject.*;
import com.discordia.user.domain.port.out.AvatarUploadRepositoryPort;
import java.time.Instant;
import java.util.*;
import org.junit.jupiter.api.*;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

class AvatarCropIntegrationTest extends AvatarIntegrationSupport {
  @Autowired MockMvc mvc;
  @Autowired UserRepository users;
  @Autowired UserProfileRepository profiles;
  @Autowired UserApplicationService userService;
  @Autowired AvatarUploadRepository uploads;
  @Autowired AvatarValidationInboxRepository inbox;
  @Autowired AvatarUploadRepositoryPort uploadPort;
  @Autowired ProcessAvatarValidationCommandHandler validation;
  private static final String CROP =
      "{\"width\":1920,\"height\":1080,\"centerX\":5000,\"centerY\":5000,\"radius\":8000}";

  @BeforeEach
  void setUp() {
    inbox.deleteAll();
    uploads.deleteAll();
    profiles.deleteAll();
    users.deleteAll();
    userService.createUser("crop@example.com", "testuser", "Password123");
    when(signedUrls.createAvatarUploadUrl(any(), any()))
        .thenAnswer(
            invocation -> {
              UUID id = UUID.randomUUID();
              return new SignedUploadUrl(
                  id,
                  "https://example.test/upload",
                  Instant.now().plusSeconds(300),
                  Map.of(),
                  "discordia-test-pending",
                  "pending/" + id);
            });
    when(signedUrls.createAvatarDownloadUrl(any()))
        .thenReturn(
            new SignedDownloadUrl("https://example.test/download", Instant.now().plusSeconds(300)));
  }

  @Test
  void persistsCropBeforeValidationAndReadsItOnlyForTheCurrentAvatar() throws Exception {
    UUID id = create();
    assertThat(uploads.findById(id).orElseThrow().getCropWidth()).isEqualTo(1920);
    mvc.perform(get("/api/v1/users/profiles/testuser/avatar").with(jwt()))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.crop").doesNotExist());
    approve(id);
    mvc.perform(get("/api/v1/users/profiles/testuser/avatar").with(jwt()))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.crop.width").value(1920))
        .andExpect(jsonPath("$.crop.radius").value(8000));
    assertThat(avatarOutbox.count()).isZero();
  }

  @Test
  void updatesCropAloneOrTogetherWithProfileAndPreservesItWhenOmitted() throws Exception {
    UUID id = create();
    approve(id);
    mvc.perform(
            patch("/api/v1/users/profiles/testuser")
                .with(jwt().jwt(j -> j.subject("testuser")))
                .contentType(MediaType.APPLICATION_JSON)
                .content(patchBody(id, 6000)))
        .andExpect(status().isOk());
    assertThat(uploads.findById(id).orElseThrow().getCropRadius()).isEqualTo(6000);
    mvc.perform(
            patch("/api/v1/users/profiles/testuser")
                .with(jwt().jwt(j -> j.subject("testuser")))
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"alias\":\"Updated alias\"}"))
        .andExpect(status().isOk());
    assertThat(uploads.findById(id).orElseThrow().getCropRadius()).isEqualTo(6000);
    mvc.perform(
            patch("/api/v1/users/profiles/testuser")
                .with(jwt().jwt(j -> j.subject("testuser")))
                .contentType(MediaType.APPLICATION_JSON)
                .content(
                    patchBody(id, 4000)
                        .replace(
                            "{\"avatarCrop\"",
                            "{\"description\":\"New description\",\"avatarCrop\"")))
        .andExpect(status().isOk());
    assertThat(uploads.findById(id).orElseThrow().getCropRadius()).isEqualTo(4000);
    assertThat(avatarOutbox.count()).isZero();
  }

  @Test
  void rejectsForeignOwnerAndStaleUploadWithoutChangingTheCurrentCrop() throws Exception {
    UUID older = create();
    approve(older);
    mvc.perform(
            patch("/api/v1/users/profiles/testuser")
                .with(jwt().jwt(j -> j.subject("otheruser")))
                .contentType(MediaType.APPLICATION_JSON)
                .content(patchBody(older, 6000)))
        .andExpect(status().isForbidden());
    UUID newer = create();
    approve(newer);
    mvc.perform(
            patch("/api/v1/users/profiles/testuser")
                .with(jwt().jwt(j -> j.subject("testuser")))
                .contentType(MediaType.APPLICATION_JSON)
                .content(patchBody(older, 6000)))
        .andExpect(status().isConflict());
    assertThat(uploads.findById(newer).orElseThrow().getCropRadius()).isEqualTo(8000);
    assertThat(uploads.findById(older).orElseThrow().getCropRadius()).isEqualTo(8000);
  }

  @Test
  void rollsBackCropIfAnotherProfileFieldIsInvalid() throws Exception {
    UUID id = create();
    approve(id);
    String body =
        patchBody(id, 6000).replace("{\"avatarCrop\"", "{\"alias\":\"   \",\"avatarCrop\"");
    mvc.perform(
            patch("/api/v1/users/profiles/testuser")
                .with(jwt().jwt(j -> j.subject("testuser")))
                .contentType(MediaType.APPLICATION_JSON)
                .content(body))
        .andExpect(status().isUnprocessableContent());
    assertThat(uploads.findById(id).orElseThrow().getCropRadius()).isEqualTo(8000);
  }

  @ParameterizedTest
  @ValueSource(
      strings = {
        "{}",
        "{\"width\":100001}",
        "{\"width\":100,\"height\":100,\"centerX\":0,\"centerY\":5000,\"radius\":10000}",
        "{\"width\":100,\"height\":100,\"centerX\":0.5,\"centerY\":5000,\"radius\":10000}",
        "{\"width\":100,\"height\":100,\"centerX\":5000,\"centerY\":5000,\"radius\":0}"
      })
  void rejectsInvalidCropBeforeSigningOrSaving(String crop) throws Exception {
    mvc.perform(
            post("/api/v1/users/profiles/testuser/avatar")
                .with(jwt().jwt(j -> j.subject("testuser")))
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"contentType\":\"image/png\",\"crop\":" + crop + "}"))
        .andExpect(status().isUnprocessableContent());
    verify(signedUrls, never()).createAvatarUploadUrl(any(), any());
    assertThat(uploads.count()).isZero();
  }

  private UUID create() throws Exception {
    return create(CROP);
  }

  @ParameterizedTest
  @ValueSource(
      strings = {
        "{\"width\":100,\"height\":200}",
        "{\"width\":100,\"height\":200,\"centerX\":null,\"centerY\":null,\"radius\":null}"
      })
  void fillsDefaultsBeforePersistingAndAlsoDuringPatch(String crop) throws Exception {
    UUID id = create(crop);
    var stored = uploads.findById(id).orElseThrow();
    assertThat(stored.getCropCenterX()).isEqualTo(5000);
    assertThat(stored.getCropCenterY()).isEqualTo(5000);
    assertThat(stored.getCropRadius()).isEqualTo(10000);
    approve(id);
    mvc.perform(
            patch("/api/v1/users/profiles/testuser")
                .with(jwt().jwt(j -> j.subject("testuser")))
                .contentType(MediaType.APPLICATION_JSON)
                .content(
                    """
            {"avatarCrop":{"uploadId":"%s","width":100,"height":200,"centerX":2500}}
            """
                        .formatted(id)))
        .andExpect(status().isOk());
    assertThat(uploads.findById(id).orElseThrow().getCropRadius()).isEqualTo(5000);
    assertThat(uploads.findById(id).orElseThrow().getCropCenterY()).isEqualTo(5000);
  }

  private UUID create(String crop) throws Exception {
    mvc.perform(
            post("/api/v1/users/profiles/testuser/avatar")
                .with(jwt().jwt(j -> j.subject("testuser")))
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"contentType\":\"image/png\",\"crop\":" + crop + "}"))
        .andExpect(status().isOk());
    return uploads.findAll().stream()
        .max(Comparator.comparingLong(e -> e.getRequestSequence()))
        .orElseThrow()
        .getUploadId();
  }

  private void approve(UUID id) {
    var attempt = uploadPort.findById(id).orElseThrow();
    var now = Instant.now();
    validation.handle(
        new ProcessAvatarValidationCommand(
            UUID.randomUUID(),
            id,
            new AvatarValidation(
                true,
                new AvatarObject(attempt.pendingBucket(), attempt.pendingObject(), 10),
                new AvatarObject("discordia-test-validated", "avatars/" + id, 20),
                new AvatarContentType("image/png"),
                100L,
                now,
                now,
                null)));
  }

  private String patchBody(UUID id, int radius) {
    return "{\"avatarCrop\":{\"uploadId\":\""
        + id
        + "\",\"width\":1920,\"height\":1080,\"centerX\":5000,\"centerY\":5000,\"radius\":"
        + radius
        + "}}";
  }
}
