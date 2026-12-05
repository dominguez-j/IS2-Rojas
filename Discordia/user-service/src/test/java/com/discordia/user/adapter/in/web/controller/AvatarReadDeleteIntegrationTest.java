package com.discordia.user.adapter.in.web.controller;

import static com.discordia.user.AvatarTestFixtures.*;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import com.discordia.user.adapter.out.persistence.*;
import com.discordia.user.adapter.out.persistence.repository.avatar.*;
import com.discordia.user.adapter.out.persistence.repository.avatar.AvatarOutboxRepository;
import com.discordia.user.adapter.out.persistence.repository.profile.UserProfileRepository;
import com.discordia.user.application.command.deleteavatar.*;
import com.discordia.user.application.command.processavatarvalidation.*;
import com.discordia.user.application.command.requestavatarupload.*;
import com.discordia.user.application.exception.AvatarDownloadUnavailableException;
import com.discordia.user.application.exception.AvatarThumbnailUnavailableException;
import com.discordia.user.application.result.*;
import com.discordia.user.application.service.UserApplicationService;
import com.discordia.user.domain.model.*;
import com.discordia.user.domain.model.valueObject.AvatarThumbnailStatus;
import com.discordia.user.domain.model.valueObject.Username;
import com.discordia.user.domain.port.out.AvatarThumbnailRepositoryPort;
import com.discordia.user.domain.port.out.AvatarUploadRepositoryPort;
import java.time.Instant;
import java.util.*;
import java.util.concurrent.*;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

class AvatarReadDeleteIntegrationTest extends AvatarIntegrationSupport {
  private static final String AVATAR = "/api/v1/users/profiles/testuser/avatar";
  @Autowired private MockMvc mvc;
  @Autowired private UserRepository users;
  @Autowired private UserProfileRepository profiles;
  @Autowired private UserApplicationService userService;
  @Autowired private AvatarUploadRepository uploads;
  @Autowired private AvatarValidationInboxRepository inbox;
  @Autowired private AvatarOutboxRepository outbox;
  @Autowired private AvatarUploadRepositoryPort uploadPort;
  @Autowired private RequestAvatarUploadCommandHandler request;
  @Autowired private ProcessAvatarValidationCommandHandler validate;
  @Autowired private DeleteAvatarCommandHandler remove;
  @Autowired private AvatarThumbnailRepositoryPort thumbnails;
  @Autowired private AvatarThumbnailRepository thumbnailEntities;

  @BeforeEach
  void setup() {
    clearData();
    profiles.deleteAll();
    users.deleteAll();
    userService.createUser("avatar-read@example.com", "testuser", "Password123");
    when(signedUrls.createAvatarUploadUrl(any(), any()))
        .thenAnswer(
            invocation -> {
              UUID id = UUID.randomUUID();
              return new SignedUploadUrl(
                  id,
                  "https://storage.googleapis.com/pending/" + id,
                  Instant.now().plusSeconds(300),
                  Map.of(),
                  "discordia-test-pending",
                  "pending/" + id);
            });
  }

  @AfterEach
  void clearData() {
    thumbnailEntities.deleteAll();
    inbox.deleteAll();
    uploads.deleteAll();
    outbox.deleteAll();
  }

  @Test
  void fallbackColorIsPersistedNormalizedAndPublicToAuthenticatedReaders() throws Exception {
    mvc.perform(get(AVATAR).with(jwt().jwt(j -> j.subject("otheruser"))))
        .andExpect(status().isOk())
        .andExpect(header().string("Cache-Control", "no-store"))
        .andExpect(jsonPath("$.url").isEmpty())
        .andExpect(jsonPath("$.fallbackColor").value("#5865F2"));
    mvc.perform(
            patch(AVATAR)
                .with(jwt().jwt(j -> j.subject("testuser")))
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"fallbackColor\":\"#ab12ef\"}"))
        .andExpect(status().isNoContent());
    mvc.perform(get(AVATAR).with(jwt().jwt(j -> j.subject("otheruser"))))
        .andExpect(jsonPath("$.fallbackColor").value("#AB12EF"));
    assertThat(avatarSettings.findById("testuser").orElseThrow().getFallbackColor())
        .isEqualTo("#AB12EF");
    verify(signedUrls, never()).createAvatarDownloadUrl(any());
  }

  @Test
  void thumbnailUsesItsOwnSignedUrlAndDimensionsWithoutSigningTheOriginal() throws Exception {
    var current = attempt();
    approve(current);
    var thumbnail = availableThumbnail(current);
    thumbnails.save(thumbnail);
    Instant expires = Instant.now().plusSeconds(300);
    when(signedUrls.createAvatarThumbnailDownloadUrl(thumbnail.output()))
        .thenReturn(new SignedDownloadUrl("https://storage.googleapis.com/thumb", expires));

    mvc.perform(get(AVATAR + "/thumbnail").with(jwt().jwt(j -> j.subject("otheruser"))))
        .andExpect(status().isOk())
        .andExpect(header().string("Cache-Control", "no-store"))
        .andExpect(jsonPath("$.uploadId").value(current.uploadId().toString()))
        .andExpect(jsonPath("$.url").value("https://storage.googleapis.com/thumb"))
        .andExpect(jsonPath("$.expiresAt").value(expires.toString()))
        .andExpect(jsonPath("$.width").value(192))
        .andExpect(jsonPath("$.height").value(256))
        .andExpect(jsonPath("$.fallbackColor").value("#5865F2"));
    verify(signedUrls).createAvatarThumbnailDownloadUrl(thumbnail.output());
    verify(signedUrls, never()).createAvatarDownloadUrl(any());
  }

  @Test
  void thumbnailEndpointReturnsMetadataAndFallbackWhenNoThumbnailExistsYet() throws Exception {
    var current = attempt();
    approve(current);

    mvc.perform(get(AVATAR + "/thumbnail").with(jwt().jwt(j -> j.subject("testuser"))))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.uploadId").value(current.uploadId().toString()))
        .andExpect(jsonPath("$.url").isEmpty())
        .andExpect(jsonPath("$.expiresAt").isEmpty())
        .andExpect(jsonPath("$.width").isEmpty())
        .andExpect(jsonPath("$.height").isEmpty())
        .andExpect(jsonPath("$.fallbackColor").value("#5865F2"));
    verify(signedUrls, never()).createAvatarThumbnailDownloadUrl(any());
  }

  @Test
  void thumbnailSigningFailureReturns503WithoutLeakingDetails() throws Exception {
    var current = attempt();
    approve(current);
    var thumbnail = availableThumbnail(current);
    thumbnails.save(thumbnail);
    when(signedUrls.createAvatarThumbnailDownloadUrl(any()))
        .thenThrow(
            new AvatarThumbnailUnavailableException(
                new IllegalStateException("sensitive provider detail")));

    mvc.perform(get(AVATAR + "/thumbnail").with(jwt().jwt(j -> j.subject("testuser"))))
        .andExpect(status().isServiceUnavailable())
        .andExpect(
            jsonPath("$.detail").value("Avatar thumbnail signing is temporarily unavailable"));
  }

  @Test
  void deletionInvalidatesThumbnailButKeepsItsRowForAudit() throws Exception {
    var current = attempt();
    approve(current);
    thumbnails.save(availableThumbnail(current));

    mvc.perform(delete(AVATAR).with(jwt().jwt(j -> j.subject("testuser"))))
        .andExpect(status().isNoContent());

    var stored = thumbnails.findById(current.uploadId()).orElseThrow();
    assertThat(stored.status()).isEqualTo(AvatarThumbnailStatus.INVALIDATED);
    assertThat(stored.invalidatedAt()).isNotNull();
    mvc.perform(get(AVATAR + "/thumbnail").with(jwt().jwt(j -> j.subject("testuser"))))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.url").isEmpty())
        .andExpect(jsonPath("$.fallbackColor").value("#5865F2"));
    verify(signedUrls, never()).createAvatarThumbnailDownloadUrl(any());
  }

  @Test
  void signsOnlyTheCurrentApprovedGenerationAndExposesAttemptStatus() throws Exception {
    var current = attempt();
    approve(current);
    var pending = attempt();
    Instant expires = Instant.now().plusSeconds(300);
    when(signedUrls.createAvatarDownloadUrl(any()))
        .thenReturn(
            new SignedDownloadUrl(
                "https://storage.googleapis.com/valid/avatar?generation=20", expires));
    mvc.perform(get(AVATAR).with(jwt().jwt(j -> j.subject("otheruser"))))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.uploadId").value(current.uploadId().toString()))
        .andExpect(
            jsonPath("$.url").value("https://storage.googleapis.com/valid/avatar?generation=20"))
        .andExpect(jsonPath("$.expiresAt").value(expires.toString()));
    verify(signedUrls).createAvatarDownloadUrl(approved(current).target());
    mvc.perform(
            get(AVATAR + "/attempts/" + pending.uploadId())
                .with(jwt().jwt(j -> j.subject("testuser"))))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.status").value("UNCONFIRMED"));
    validate.handle(
        new ProcessAvatarValidationCommand(
            UUID.randomUUID(), pending.uploadId(), rejected(pending)));
    mvc.perform(
            get(AVATAR + "/attempts/" + pending.uploadId())
                .with(jwt().jwt(j -> j.subject("testuser"))))
        .andExpect(jsonPath("$.status").value("REJECTED"))
        .andExpect(jsonPath("$.reason").value("INVALID_IMAGE"));
  }

  @Test
  void deletionIsIdempotentAndLateApprovalsCannotRestoreCancelledUploads() throws Exception {
    mvc.perform(
            patch(AVATAR)
                .with(jwt().jwt(j -> j.subject("testuser")))
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"fallbackColor\":\"#123456\"}"))
        .andExpect(status().isNoContent());
    var current = attempt();
    approve(current);
    var pending = attempt();
    mvc.perform(delete(AVATAR).with(jwt().jwt(j -> j.subject("testuser"))))
        .andExpect(status().isNoContent());
    mvc.perform(delete(AVATAR).with(jwt().jwt(j -> j.subject("testuser"))))
        .andExpect(status().isNoContent());
    assertThat(outbox.count()).isEqualTo(2);
    assertThat(uploadPort.findById(pending.uploadId()).orElseThrow().statusReason())
        .isEqualTo("REMOVED");
    approve(pending);
    approve(current);
    assertThat(uploadPort.findCurrent(new Username("testuser"))).isEmpty();
    assertThat(outbox.count()).isEqualTo(2);
    mvc.perform(get(AVATAR).with(jwt().jwt(j -> j.subject("testuser"))))
        .andExpect(jsonPath("$.url").isEmpty())
        .andExpect(jsonPath("$.fallbackColor").value("#123456"));
    var newUpload = attempt();
    approve(newUpload);
    assertThat(uploadPort.findCurrent(new Username("testuser")).orElseThrow().uploadId())
        .isEqualTo(newUpload.uploadId());
  }

  @Test
  void removalRollsBackReferenceAndWatermarkWhenOutboxFails() {
    var current = attempt();
    approve(current);
    doThrow(new IllegalStateException("Cannot write cleanup"))
        .when(cleanup)
        .recordAvatarDeletionAndEnqueueRequest(any());
    assertThatThrownBy(
            () -> remove.handle(new DeleteAvatarCommand("testuser", new Username("testuser"))))
        .isInstanceOf(IllegalStateException.class);
    assertThat(uploadPort.findCurrent(new Username("testuser"))).isPresent();
    assertThat(avatarSettings.findById("testuser")).isEmpty();
  }

  @Test
  void approvalRacingWithDeletionAlwaysEndsWithoutCurrentAvatar() throws Exception {
    var pending = attempt();
    var start = new CountDownLatch(1);
    try (var executor = Executors.newFixedThreadPool(2)) {
      var first =
          executor.submit(
              () -> {
                start.await();
                approve(pending);
                return null;
              });
      var second =
          executor.submit(
              () -> {
                start.await();
                remove.handle(new DeleteAvatarCommand("testuser", new Username("testuser")));
                return null;
              });
      start.countDown();
      first.get(20, TimeUnit.SECONDS);
      second.get(20, TimeUnit.SECONDS);
    }
    assertThat(uploadPort.findCurrent(new Username("testuser"))).isEmpty();
    assertThat(uploadPort.findById(pending.uploadId()).orElseThrow().statusReason())
        .isEqualTo("REMOVED");
    assertThat(outbox.count()).isEqualTo(1);
  }

  @Test
  void protectsModificationsAndPrivateAttemptStatusAndValidatesColor() throws Exception {
    var pending = attempt();
    mvc.perform(get(AVATAR)).andExpect(status().isUnauthorized());
    mvc.perform(delete(AVATAR).with(jwt().jwt(j -> j.subject("otheruser"))))
        .andExpect(status().isForbidden());
    mvc.perform(
            patch(AVATAR)
                .with(jwt().jwt(j -> j.subject("otheruser")))
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"fallbackColor\":\"#123456\"}"))
        .andExpect(status().isForbidden());
    mvc.perform(
            get(AVATAR + "/attempts/" + pending.uploadId())
                .with(jwt().jwt(j -> j.subject("otheruser"))))
        .andExpect(status().isForbidden());
    mvc.perform(
            get(AVATAR + "/attempts/" + UUID.randomUUID())
                .with(jwt().jwt(j -> j.subject("testuser"))))
        .andExpect(status().isNotFound());
    mvc.perform(
            patch(AVATAR)
                .with(jwt().jwt(j -> j.subject("testuser")))
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"fallbackColor\":\"red\"}"))
        .andExpect(status().isUnprocessableContent());
  }

  @Test
  void missingOrInactiveProfileReturns404AndSigningFailureReturns503() throws Exception {
    var current = attempt();
    approve(current);
    when(signedUrls.createAvatarDownloadUrl(any()))
        .thenThrow(
            new AvatarDownloadUnavailableException(new IllegalStateException("sensitive detail")));
    mvc.perform(get(AVATAR).with(jwt().jwt(j -> j.subject("testuser"))))
        .andExpect(status().isServiceUnavailable())
        .andExpect(
            jsonPath("$.detail").value("Avatar download signing is temporarily unavailable"));
    profiles.deleteAll();
    mvc.perform(get(AVATAR).with(jwt().jwt(j -> j.subject("testuser"))))
        .andExpect(status().isNotFound());
    mvc.perform(get(AVATAR + "/thumbnail").with(jwt().jwt(j -> j.subject("testuser"))))
        .andExpect(status().isNotFound());
    mvc.perform(delete(AVATAR).with(jwt().jwt(j -> j.subject("testuser"))))
        .andExpect(status().isNotFound());
  }

  private AvatarUpload attempt() {
    return uploadPort
        .findById(
            request
                .handle(
                    new RequestAvatarUploadCommand(
                        "testuser", new Username("testuser"), "image/png"))
                .uploadId())
        .orElseThrow();
  }

  private void approve(AvatarUpload attempt) {
    validate.handle(
        new ProcessAvatarValidationCommand(
            UUID.randomUUID(), attempt.uploadId(), approved(attempt)));
  }
}
