package com.discordia.user.application.command.requestavatarupload;

import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.*;

import com.discordia.user.application.command.registeravatarupload.RegisterAvatarUploadCommandHandler;
import com.discordia.user.application.port.out.SignedUrlProvider;
import com.discordia.user.application.port.out.UserRepositoryPort;
import com.discordia.user.application.result.SignedUploadUrl;
import com.discordia.user.domain.exception.InvalidAvatarContentTypeException;
import com.discordia.user.domain.exception.ProfileNotFoundException;
import com.discordia.user.domain.exception.UserAccessDeniedException;
import com.discordia.user.domain.model.User;
import com.discordia.user.domain.model.UserProfile;
import com.discordia.user.domain.model.valueObject.AvatarContentType;
import com.discordia.user.domain.model.valueObject.Username;
import com.discordia.user.domain.port.out.UserProfileRepositoryPort;
import java.time.Instant;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class RequestAvatarUploadCommandHandlerTest {
  private final UserRepositoryPort users = mock(UserRepositoryPort.class);
  private final UserProfileRepositoryPort profiles = mock(UserProfileRepositoryPort.class);
  private final SignedUrlProvider signedUrls = mock(SignedUrlProvider.class);
  private final RegisterAvatarUploadCommandHandler register =
      mock(RegisterAvatarUploadCommandHandler.class);
  private final RequestAvatarUploadCommandHandler handler =
      new RequestAvatarUploadCommandHandlerImpl(users, profiles, signedUrls, register);
  private final Username owner = new Username("testuser");

  @Test
  void signsOnlyForActiveOwnerAndProfile() {
    when(users.findByUsername(owner))
        .thenReturn(Optional.of(new User("owner@example.com", "testuser", "hash")));
    when(profiles.findProfileWithoutLogicalDeletionByOwnerUsername(owner))
        .thenReturn(Optional.of(mock(UserProfile.class)));
    var result =
        new SignedUploadUrl(
            UUID.randomUUID(),
            "https://storage.googleapis.com/object",
            Instant.now().plusSeconds(300),
            Map.of(),
            "test-pending",
            "unused-in-mocked-registration");
    when(signedUrls.createAvatarUploadUrl(
            new Username("testuser"), new AvatarContentType("image/png")))
        .thenReturn(result);
    var crop =
        new com.discordia.user.domain.model.valueObject.AvatarCrop(1920, 1080, 5000, 5000, 8000);
    assertSame(
        result,
        handler.handle(new RequestAvatarUploadCommand(" TESTUSER ", owner, "image/png", crop)));
    verify(profiles, never()).saveProfile(any());
    verify(register)
        .handle(org.mockito.ArgumentMatchers.argThat(command -> command.crop().equals(crop)));
  }

  @Test
  void rejectsOtherOrMissingRequesterBeforeAccessingStorage() {
    assertThrows(
        UserAccessDeniedException.class,
        () ->
            handler.handle(
                new RequestAvatarUploadCommand(
                    "testuser", new Username("otheruser"), "image/png")));
    assertThrows(
        UserAccessDeniedException.class,
        () -> handler.handle(new RequestAvatarUploadCommand("testuser", null, "image/png")));
    verifyNoInteractions(users, profiles, signedUrls);
  }

  @Test
  void rejectsInvalidMimeWithoutSigning() {
    assertThrows(
        InvalidAvatarContentTypeException.class,
        () -> handler.handle(new RequestAvatarUploadCommand("testuser", owner, "text/plain")));
    verifyNoInteractions(users, profiles, signedUrls);
  }

  @Test
  void rejectsMissingOwnerAndMissingProfile() {
    assertThrows(
        ProfileNotFoundException.class,
        () -> handler.handle(new RequestAvatarUploadCommand("testuser", owner, "image/png")));
    when(users.findByUsername(owner))
        .thenReturn(Optional.of(new User("owner@example.com", "testuser", "hash")));
    assertThrows(
        ProfileNotFoundException.class,
        () -> handler.handle(new RequestAvatarUploadCommand("testuser", owner, "image/png")));
    verifyNoInteractions(signedUrls);
  }

  @Test
  void rejectsDeletedOwner() {
    when(users.findByUsername(owner))
        .thenReturn(
            Optional.of(
                new User(
                    "owner@example.com",
                    owner,
                    "hash",
                    Instant.now(),
                    null,
                    null,
                    Instant.now(),
                    owner)));
    assertThrows(
        ProfileNotFoundException.class,
        () -> handler.handle(new RequestAvatarUploadCommand("testuser", owner, "image/png")));
    verifyNoInteractions(profiles, signedUrls);
  }
}
