package com.discordia.user.adapter.in.web.service;

import static com.discordia.user.TestIds.TWO;
import static com.discordia.user.TestUsernames.TEST_USER;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.discordia.user.adapter.in.web.dto.AvatarUploadRequest;
import com.discordia.user.adapter.in.web.dto.UpdateUserProfileRequest;
import com.discordia.user.adapter.in.web.mapper.AvatarCropWebMapper;
import com.discordia.user.application.command.deleteavatar.DeleteAvatarCommandHandler;
import com.discordia.user.application.command.requestavatarupload.RequestAvatarUploadCommand;
import com.discordia.user.application.command.requestavatarupload.RequestAvatarUploadCommandHandler;
import com.discordia.user.application.command.updateprofile.UpdateUserProfileCommand;
import com.discordia.user.application.command.updateprofile.UpdateUserProfileCommandHandler;
import com.discordia.user.application.query.getavatar.GetAvatarQueryHandler;
import com.discordia.user.application.query.getavatarattempt.GetAvatarAttemptQueryHandler;
import com.discordia.user.application.query.getavatarthumbnail.GetAvatarThumbnailQueryHandler;
import com.discordia.user.application.query.getprofile.GetUserProfileQuery;
import com.discordia.user.application.query.getprofile.GetUserProfileQueryHandler;
import com.discordia.user.application.result.SignedUploadUrl;
import com.discordia.user.application.result.UserProfileDetails;
import com.discordia.user.domain.exception.UserAccessDeniedException;
import com.discordia.user.domain.model.valueObject.UserProfileState;
import java.security.Principal;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

class UserProfileModelServiceImplTest {
  private GetUserProfileQueryHandler queryHandler;
  private UpdateUserProfileCommandHandler updateHandler;
  private UserProfileModelService modelService;
  private RequestAvatarUploadCommandHandler avatarHandler;

  @BeforeEach
  void setUp() {
    queryHandler = mock(GetUserProfileQueryHandler.class);
    updateHandler = mock(UpdateUserProfileCommandHandler.class);
    avatarHandler = mock(RequestAvatarUploadCommandHandler.class);
    modelService =
        new UserProfileModelServiceImpl(
            queryHandler,
            updateHandler,
            avatarHandler,
            mock(GetAvatarQueryHandler.class),
            mock(DeleteAvatarCommandHandler.class),
            mock(
                com.discordia.user.application.command.updateavatarcolor
                    .UpdateAvatarColorCommandHandler.class),
            mock(GetAvatarAttemptQueryHandler.class),
            mock(GetAvatarThumbnailQueryHandler.class),
            org.mapstruct.factory.Mappers.getMapper(AvatarCropWebMapper.class));
  }

  @Test
  void shouldMapAvatarUploadAndRejectUnauthenticatedRequester() {
    UUID uploadId = UUID.randomUUID();
    Instant expiration = Instant.parse("2026-10-03T12:05:00Z");
    when(avatarHandler.handle(any()))
        .thenReturn(
            new SignedUploadUrl(
                uploadId,
                "https://storage.googleapis.com/pending/object",
                expiration,
                Map.of("Content-Type", "image/png"),
                "test-pending",
                "pending/" + uploadId));
    var request = new AvatarUploadRequest("image/png");
    var result = modelService.createAvatarUpload("TESTUSER", request, TEST_USER::value);
    var captor = ArgumentCaptor.forClass(RequestAvatarUploadCommand.class);
    verify(avatarHandler).handle(captor.capture());
    assertEquals(TEST_USER, captor.getValue().requesterUsername());
    assertEquals("TESTUSER", captor.getValue().username());
    assertEquals("image/png", captor.getValue().contentType());
    assertEquals(uploadId, result.uploadId());
    assertEquals("PUT", result.method());
    assertEquals(expiration, result.expiresAt());
    assertThrows(
        UserAccessDeniedException.class,
        () -> modelService.createAvatarUpload("testuser", request, null));
  }

  @Test
  void shouldMapHttpInputToQueryAndResultToResponse() {
    Instant createdAt = Instant.parse("2026-09-29T12:00:00Z");
    when(queryHandler.handle(any()))
        .thenReturn(
            new UserProfileDetails(
                TWO,
                "testuser",
                "Test User",
                "About",
                UserProfileState.ONLINE,
                createdAt,
                null,
                null,
                "owner@example.com",
                "",
                null));
    Principal principal = TEST_USER::value;

    var response = modelService.getByUsername(" TestUser ", principal);

    ArgumentCaptor<GetUserProfileQuery> query = ArgumentCaptor.forClass(GetUserProfileQuery.class);
    verify(queryHandler).handle(query.capture());
    assertEquals(" TestUser ", query.getValue().username());
    assertEquals(TEST_USER, query.getValue().requesterUsername());
    assertEquals("testuser", response.username());
    assertEquals(createdAt, response.metadata().createdAt());
    assertEquals("owner@example.com", response.email());
  }

  @Test
  void shouldRejectMissingOrMalformedPrincipal() {
    assertThrows(
        UserAccessDeniedException.class, () -> modelService.getByUsername("testuser", null));
    assertThrows(
        UserAccessDeniedException.class, () -> modelService.getByUsername("testuser", () -> "ab"));
  }

  @Test
  void shouldMapPatchInputToCommandAndResultToResponse() {
    Instant updatedAt = Instant.parse("2026-09-30T12:00:00Z");
    when(updateHandler.handle(any()))
        .thenReturn(
            new UserProfileDetails(
                TWO,
                "testuser",
                "New Alias",
                "New description",
                UserProfileState.IDLE,
                updatedAt.minusSeconds(60),
                updatedAt,
                null,
                "owner@example.com",
                "",
                null));

    var response =
        modelService.update(
            "TestUser",
            new UpdateUserProfileRequest(
                " New Alias ", " New description ", UserProfileState.IDLE, null),
            TEST_USER::value);

    ArgumentCaptor<UpdateUserProfileCommand> command =
        ArgumentCaptor.forClass(UpdateUserProfileCommand.class);
    verify(updateHandler).handle(command.capture());
    assertEquals("TestUser", command.getValue().username());
    assertEquals(TEST_USER, command.getValue().requesterUsername());
    assertEquals(" New Alias ", command.getValue().alias());
    assertEquals("New Alias", response.alias());
    assertEquals(updatedAt, response.metadata().updatedAt());
  }
}
