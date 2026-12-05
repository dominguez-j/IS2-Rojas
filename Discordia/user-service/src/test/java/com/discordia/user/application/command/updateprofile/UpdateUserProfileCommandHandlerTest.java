package com.discordia.user.application.command.updateprofile;

import static com.discordia.user.TestIds.TWO;
import static com.discordia.user.TestUsernames.OTHER_USER;
import static com.discordia.user.TestUsernames.TEST_USER;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.discordia.user.application.port.out.PresenceStateNotifier;
import com.discordia.user.application.port.out.UserRepositoryPort;
import com.discordia.user.application.query.getprofile.GetUserProfileMapper;
import com.discordia.user.domain.exception.AvatarCropTargetChangedException;
import com.discordia.user.domain.exception.InvalidTextInputException;
import com.discordia.user.domain.exception.ProfileNotFoundException;
import com.discordia.user.domain.exception.UserAccessDeniedException;
import com.discordia.user.domain.model.User;
import com.discordia.user.domain.model.UserProfile;
import com.discordia.user.domain.model.valueObject.Alias;
import com.discordia.user.domain.model.valueObject.AvatarCrop;
import com.discordia.user.domain.model.valueObject.AvatarCropChange;
import com.discordia.user.domain.model.valueObject.CreationDate;
import com.discordia.user.domain.model.valueObject.Description;
import com.discordia.user.domain.model.valueObject.ProfileMetadata;
import com.discordia.user.domain.model.valueObject.UserProfileState;
import com.discordia.user.domain.model.valueObject.UserProfileStateSource;
import com.discordia.user.domain.model.valueObject.Username;
import com.discordia.user.domain.port.out.AvatarUploadRepositoryPort;
import com.discordia.user.domain.port.out.UserProfileRepositoryPort;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mapstruct.factory.Mappers;

class UpdateUserProfileCommandHandlerTest {
  private static final Instant UPDATED_AT = Instant.parse("2026-09-30T12:00:00Z");

  private UserProfileRepositoryPort profileRepository;
  private UserRepositoryPort userRepository;
  private UpdateUserProfileCommandHandler handler;
  private final AvatarUploadRepositoryPort uploads = mock(AvatarUploadRepositoryPort.class);
  private final PresenceStateNotifier presenceNotifier = mock(PresenceStateNotifier.class);

  @BeforeEach
  void setUp() {
    when(uploads.lockOwner(any())).thenReturn(true);
    profileRepository = mock(UserProfileRepositoryPort.class);
    userRepository = mock(UserRepositoryPort.class);
    handler =
        new UpdateUserProfileCommandHandlerImpl(
            profileRepository,
            userRepository,
            Mappers.getMapper(UpdateUserProfileMapper.class),
            Mappers.getMapper(GetUserProfileMapper.class),
            Clock.fixed(UPDATED_AT, ZoneOffset.UTC),
            uploads,
            presenceNotifier);
  }

  @Test
  void shouldUpdateAllMutableFieldsAndMetadataForOwner() {
    UserProfile profile = profile();
    when(userRepository.findByUsername(TEST_USER)).thenReturn(Optional.of(owner()));
    when(profileRepository.findProfileWithoutLogicalDeletionByOwnerUsername(
            new Username("testuser")))
        .thenReturn(Optional.of(profile));
    when(profileRepository.saveProfile(profile)).thenReturn(profile);

    var result = handler.handle(command(TEST_USER, " New Alias ", " New description "));

    assertEquals(TWO, result.profileId());
    assertEquals("testuser", result.username());
    assertEquals("New Alias", result.alias());
    assertEquals("New description", result.description());
    assertEquals(UserProfileState.IDLE, result.state());
    assertEquals(UPDATED_AT, result.updatedAt());
    assertEquals("owner@example.com", result.email());
    verify(profileRepository).saveProfile(profile);
  }

  @Test
  void shouldRejectUpdatesFromAnotherUser() {
    when(userRepository.findByUsername(TEST_USER)).thenReturn(Optional.of(owner()));

    assertThrows(
        UserAccessDeniedException.class,
        () -> handler.handle(command(OTHER_USER, "New Alias", null)));

    verify(profileRepository, never()).findProfileWithoutLogicalDeletionByOwnerUsername(any());
    verify(profileRepository, never()).saveProfile(any());
  }

  @Test
  void shouldFailWhenProfileDoesNotExist() {
    when(userRepository.findByUsername(TEST_USER)).thenReturn(Optional.of(owner()));
    when(profileRepository.findProfileWithoutLogicalDeletionByOwnerUsername(any()))
        .thenReturn(Optional.empty());

    assertThrows(
        ProfileNotFoundException.class,
        () -> handler.handle(command(TEST_USER, "New Alias", null)));
  }

  @Test
  void shouldRejectMalformedInputBeforeSaving() {
    when(userRepository.findByUsername(TEST_USER)).thenReturn(Optional.of(owner()));
    when(profileRepository.findProfileWithoutLogicalDeletionByOwnerUsername(any()))
        .thenReturn(Optional.of(profile()));

    assertThrows(
        InvalidTextInputException.class,
        () -> handler.handle(command(TEST_USER, "New\0Alias", null)));

    verify(profileRepository, never()).saveProfile(any());
  }

  @Test
  void updatesOnlyTheCurrentAvatarUnderOwnerLockAndTouchesProfile() {
    handler =
        new UpdateUserProfileCommandHandlerImpl(
            profileRepository,
            userRepository,
            Mappers.getMapper(UpdateUserProfileMapper.class),
            Mappers.getMapper(GetUserProfileMapper.class),
            Clock.fixed(UPDATED_AT.plusNanos(789), ZoneOffset.UTC),
            uploads,
            presenceNotifier);
    var profile = profile();
    var attempt = com.discordia.user.AvatarTestFixtures.upload(1);
    var current =
        attempt.applyImageValidationResult(
            com.discordia.user.AvatarTestFixtures.approved(attempt), true);
    var crop = new AvatarCrop(1920, 1080, 5000, 5000, 8000);
    when(userRepository.findByUsername(TEST_USER)).thenReturn(Optional.of(owner()));
    when(uploads.lockOwner(TEST_USER)).thenReturn(true);
    when(uploads.findCurrent(TEST_USER)).thenReturn(Optional.of(current));
    when(profileRepository.findProfileWithoutLogicalDeletionByOwnerUsername(TEST_USER))
        .thenReturn(Optional.of(profile));
    when(profileRepository.saveProfile(profile)).thenReturn(profile);
    handler.handle(
        UpdateUserProfileCommand.builder()
            .username("testuser")
            .requesterUsername(TEST_USER)
            .avatarCrop(new AvatarCropChange(current.uploadId(), crop))
            .build());
    var order = org.mockito.Mockito.inOrder(uploads, profileRepository);
    order.verify(uploads).lockOwner(TEST_USER);
    order.verify(profileRepository).findProfileWithoutLogicalDeletionByOwnerUsername(TEST_USER);
    order.verify(uploads).findCurrent(TEST_USER);
    order.verify(uploads).save(current.withCrop(crop));
    assertEquals(UPDATED_AT, profile.metadata().updatedAt());
  }

  @Test
  void rejectsCropWhenNoCurrentAvatarMatches() {
    when(userRepository.findByUsername(TEST_USER)).thenReturn(Optional.of(owner()));
    when(uploads.lockOwner(TEST_USER)).thenReturn(true);
    when(profileRepository.findProfileWithoutLogicalDeletionByOwnerUsername(TEST_USER))
        .thenReturn(Optional.of(profile()));
    var crop = new AvatarCrop(100, 100, 5000, 5000, 10000);
    var change = new AvatarCropChange(java.util.UUID.randomUUID(), crop);
    assertThrows(
        AvatarCropTargetChangedException.class,
        () ->
            handler.handle(
                UpdateUserProfileCommand.builder()
                    .username("testuser")
                    .requesterUsername(TEST_USER)
                    .avatarCrop(change)
                    .build()));
    verify(uploads, never()).save(any());
    verify(profileRepository, never()).saveProfile(any());
  }

  @Test
  void notifiesPresenceOnlyWhenTheStateActuallyChanges() {
    UserProfile profile = profile();
    when(userRepository.findByUsername(TEST_USER)).thenReturn(Optional.of(owner()));
    when(profileRepository.findProfileWithoutLogicalDeletionByOwnerUsername(TEST_USER))
        .thenReturn(Optional.of(profile));
    when(profileRepository.saveProfile(profile)).thenReturn(profile);

    handler.handle(command(TEST_USER, null, null));
    verify(presenceNotifier).notifyAfterCommit(TEST_USER, UserProfileState.IDLE);

    handler.handle(command(TEST_USER, "Same State", null));
    verify(presenceNotifier, org.mockito.Mockito.times(1)).notifyAfterCommit(any(), any());
  }

  @Test
  void inactivityNeverOverridesAManualChoiceNorNotifies() {
    UserProfile profile = profile();
    profile.changeState(UserProfileState.DO_NOT_DISTURB, UPDATED_AT);
    when(userRepository.findByUsername(TEST_USER)).thenReturn(Optional.of(owner()));
    when(profileRepository.findProfileWithoutLogicalDeletionByOwnerUsername(TEST_USER))
        .thenReturn(Optional.of(profile));
    when(profileRepository.saveProfile(profile)).thenReturn(profile);

    var result =
        handler.handle(
            UpdateUserProfileCommand.builder()
                .username("testuser")
                .requesterUsername(TEST_USER)
                .state(UserProfileState.IDLE)
                .stateSource(UserProfileStateSource.INACTIVITY)
                .build());

    assertEquals(UserProfileState.DO_NOT_DISTURB, result.state());
    assertEquals(UserProfileStateSource.MANUAL, result.stateSource());
    verify(presenceNotifier, never()).notifyAfterCommit(any(), any());
  }

  private UpdateUserProfileCommand command(
      Username requesterUsername, String alias, String description) {
    return UpdateUserProfileCommand.builder()
        .username(" TestUser ")
        .requesterUsername(requesterUsername)
        .alias(alias)
        .description(description)
        .state(UserProfileState.IDLE)
        .build();
  }

  private User owner() {
    return new User(
        "owner@example.com",
        TEST_USER,
        "hash",
        Instant.parse("2026-09-29T12:00:00Z"),
        null,
        null,
        null,
        null);
  }

  private UserProfile profile() {
    return new UserProfile(
        TWO,
        new Username("testuser"),
        new Alias("Test User"),
        new Description("About"),
        UserProfileState.ONLINE,
        "",
        new ProfileMetadata(new CreationDate(Instant.parse("2026-09-29T12:00:00Z")), null, null));
  }
}
