package com.discordia.bis.adapter.in.http;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.discordia.bis.application.exception.AvatarReservationConflict;
import com.discordia.bis.application.exception.AvatarSigningFailure;
import com.discordia.bis.application.exception.ExpiredAvatarReservation;
import com.discordia.bis.application.exception.InvalidAvatarUrlRequest;
import com.discordia.bis.application.exception.PersistenceFailure;
import com.discordia.bis.application.port.out.ContractVault;
import com.discordia.bis.application.result.AvatarDownloadGrant;
import com.discordia.bis.application.result.AvatarUploadGrant;
import com.discordia.bis.application.usecase.avatarUrl.prepareUpload.PrepareAvatarUploadUseCase;
import com.discordia.bis.application.usecase.avatarUrl.signAvatarDownload.SignAvatarDownloadUseCase;
import com.discordia.bis.application.usecase.avatarUrl.signThumbnailDownload.SignAvatarThumbnailDownloadUseCase;
import java.net.URI;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

class AvatarUrlControllerTest {
  private static final UUID KEY = UUID.randomUUID();
  private static final String BODY = "{\"owner\":\"lucia\",\"content_type\":\"image/png\"}";

  private final PrepareAvatarUploadUseCase prepare = mock(PrepareAvatarUploadUseCase.class);
  private final SignAvatarDownloadUseCase signDownload = mock(SignAvatarDownloadUseCase.class);
  private final SignAvatarThumbnailDownloadUseCase signThumbnail =
      mock(SignAvatarThumbnailDownloadUseCase.class);
  private final MockMvc mvc =
      MockMvcBuilders.standaloneSetup(new AvatarUrlController(prepare, signDownload, signThumbnail))
          .build();

  @Test
  void returnsTheReservationAndRequiredHeadersAfterCommit() throws Exception {
    var id = UUID.randomUUID();
    when(prepare.prepare("lucia", KEY, "image/png"))
        .thenReturn(
            new AvatarUploadGrant(
                id,
                URI.create("https://storage.example.test/pending/" + id),
                Map.of("Content-Type", "image/png"),
                Instant.parse("2026-10-03T12:05:00Z"),
                "avatar-pending",
                "pending/" + id));

    mvc.perform(
            post(ContractVault.AVATAR_UPLOAD_PATH)
                .header("Idempotency-Key", KEY)
                .contentType(MediaType.APPLICATION_JSON)
                .content(BODY))
        .andExpect(status().isOk())
        .andExpect(header().string("Cache-Control", "no-store"))
        .andExpect(jsonPath("$.upload_id").value(id.toString()))
        .andExpect(jsonPath("$.method").value("PUT"))
        .andExpect(jsonPath("$.object_reference.bucket").value("avatar-pending"))
        .andExpect(jsonPath("$.object_reference.object").value("pending/" + id));
  }

  @Test
  void returnsTheSignedDownloadForTheExactGeneration() throws Exception {
    var object = "avatars/" + UUID.randomUUID();
    when(signDownload.handle(object, "123456789"))
        .thenReturn(
            new AvatarDownloadGrant(
                URI.create("https://storage.example.test/" + object + "?generation=123456789"),
                Instant.parse("2026-10-03T12:05:00Z")));

    mvc.perform(
            post(ContractVault.AVATAR_DOWNLOAD_PATH)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"object\":\"" + object + "\",\"generation\":\"123456789\"}"))
        .andExpect(status().isOk())
        .andExpect(header().string("Cache-Control", "no-store"))
        .andExpect(
            jsonPath("$.url")
                .value("https://storage.example.test/" + object + "?generation=123456789"))
        .andExpect(jsonPath("$.expires_at").value("2026-10-03T12:05:00Z"));
  }

  @Test
  void mapsInvalidDownloadReferencesAndSigningFailures() throws Exception {
    doThrow(new InvalidAvatarUrlRequest()).when(signDownload).handle("pending/other", "1");
    mvc.perform(
            post(ContractVault.AVATAR_DOWNLOAD_PATH)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"object\":\"pending/other\",\"generation\":\"1\"}"))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.code").value("INVALID_REQUEST"));

    doThrow(new AvatarSigningFailure(new IllegalStateException("synthetic")))
        .when(signDownload)
        .handle(any(), any());
    mvc.perform(
            post(ContractVault.AVATAR_DOWNLOAD_PATH)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"object\":\"avatars/other\",\"generation\":\"1\"}"))
        .andExpect(status().isServiceUnavailable())
        .andExpect(jsonPath("$.code").value("SIGNING_UNAVAILABLE"));
  }

  @Test
  void returnsTheSignedThumbnailForTheExactGeneration() throws Exception {
    var object = "thumbnails/" + UUID.randomUUID() + ".webp";
    when(signThumbnail.handle(object, "987654321"))
        .thenReturn(
            new AvatarDownloadGrant(
                URI.create("https://storage.example.test/" + object + "?generation=987654321"),
                Instant.parse("2026-10-03T12:05:00Z")));

    mvc.perform(
            post(ContractVault.AVATAR_THUMBNAIL_DOWNLOAD_PATH)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"object\":\"" + object + "\",\"generation\":\"987654321\"}"))
        .andExpect(status().isOk())
        .andExpect(header().string("Cache-Control", "no-store"))
        .andExpect(
            jsonPath("$.url")
                .value("https://storage.example.test/" + object + "?generation=987654321"))
        .andExpect(jsonPath("$.expires_at").value("2026-10-03T12:05:00Z"));
  }

  @Test
  void mapsInvalidThumbnailReferencesAndSigningFailures() throws Exception {
    doThrow(new InvalidAvatarUrlRequest()).when(signThumbnail).handle("avatars/other", "1");
    mvc.perform(
            post(ContractVault.AVATAR_THUMBNAIL_DOWNLOAD_PATH)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"object\":\"avatars/other\",\"generation\":\"1\"}"))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.code").value("INVALID_REQUEST"));

    doThrow(new AvatarSigningFailure(new IllegalStateException("synthetic")))
        .when(signThumbnail)
        .handle(any(), any());
    mvc.perform(
            post(ContractVault.AVATAR_THUMBNAIL_DOWNLOAD_PATH)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"object\":\"thumbnails/other.webp\",\"generation\":\"1\"}"))
        .andExpect(status().isServiceUnavailable())
        .andExpect(jsonPath("$.code").value("SIGNING_UNAVAILABLE"));
  }

  @Test
  void mapsInvalidInputAndConflictsWithoutDetails() throws Exception {
    mvc.perform(
            post(ContractVault.AVATAR_UPLOAD_PATH)
                .contentType(MediaType.APPLICATION_JSON)
                .content(BODY))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.code").value("INVALID_REQUEST"));

    doThrow(new AvatarReservationConflict()).when(prepare).prepare(any(), any(), any());
    mvc.perform(
            post(ContractVault.AVATAR_UPLOAD_PATH)
                .header("Idempotency-Key", KEY)
                .contentType(MediaType.APPLICATION_JSON)
                .content(BODY))
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.code").value("IDEMPOTENCY_CONFLICT"));

    doThrow(new ExpiredAvatarReservation()).when(prepare).prepare(any(), any(), any());
    mvc.perform(
            post(ContractVault.AVATAR_UPLOAD_PATH)
                .header("Idempotency-Key", KEY)
                .contentType(MediaType.APPLICATION_JSON)
                .content(BODY))
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.code").value("UPLOAD_EXPIRED"));
  }

  @Test
  void mapsTechnicalSigningFailuresToUnavailable() throws Exception {
    doThrow(new AvatarSigningFailure(new IllegalStateException("synthetic")))
        .when(prepare)
        .prepare(any(), any(), any());
    mvc.perform(
            post(ContractVault.AVATAR_UPLOAD_PATH)
                .header("Idempotency-Key", KEY)
                .contentType(MediaType.APPLICATION_JSON)
                .content(BODY))
        .andExpect(status().isServiceUnavailable())
        .andExpect(jsonPath("$.code").value("SIGNING_UNAVAILABLE"));

    doThrow(new PersistenceFailure(new IllegalStateException("synthetic")))
        .when(prepare)
        .prepare(any(), any(), any());
    mvc.perform(
            post(ContractVault.AVATAR_UPLOAD_PATH)
                .header("Idempotency-Key", KEY)
                .contentType(MediaType.APPLICATION_JSON)
                .content(BODY))
        .andExpect(status().isServiceUnavailable())
        .andExpect(jsonPath("$.code").value("RESERVATION_UNAVAILABLE"));
  }
}
