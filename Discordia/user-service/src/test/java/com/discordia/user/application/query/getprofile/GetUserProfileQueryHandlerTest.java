package com.discordia.user.application.query.getprofile;

import static com.discordia.user.TestIds.TWO;
import static com.discordia.user.TestUsernames.OTHER_USER;
import static com.discordia.user.TestUsernames.TEST_USER;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.discordia.user.application.port.out.UserRepositoryPort;
import com.discordia.user.domain.exception.InvalidTextInputException;
import com.discordia.user.domain.exception.ProfileNotFoundException;
import com.discordia.user.domain.model.AccountStatus;
import com.discordia.user.domain.model.PlatformRole;
import com.discordia.user.domain.model.User;
import com.discordia.user.domain.model.UserProfile;
import com.discordia.user.domain.model.valueObject.Alias;
import com.discordia.user.domain.model.valueObject.CreationDate;
import com.discordia.user.domain.model.valueObject.Description;
import com.discordia.user.domain.model.valueObject.ProfileMetadata;
import com.discordia.user.domain.model.valueObject.UserProfileState;
import com.discordia.user.domain.model.valueObject.Username;
import com.discordia.user.domain.port.out.UserProfileRepositoryPort;
import java.time.Instant;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mapstruct.factory.Mappers;

class GetUserProfileQueryHandlerTest {
  private UserProfileRepositoryPort profileRepository;
  private UserRepositoryPort userRepository;
  private GetUserProfileQueryHandler handler;

  @BeforeEach
  void setUp() {
    profileRepository = mock(UserProfileRepositoryPort.class);
    userRepository = mock(UserRepositoryPort.class);
    handler =
        new GetUserProfileQueryHandlerImpl(
            profileRepository,
            userRepository,
            Mappers.getMapper(GetUserProfileMapper.class),
            new com.discordia.user.domain.modelService.profile.ProfileVisibilityServiceImpl());
  }

  @Test
  void shouldSanitizeUsernameAndIncludeEmailForOwner() {
    UserProfile profile = profile();
    User user = user(AccountStatus.ACTIVE);
    when(profileRepository.findProfileWithoutLogicalDeletionByOwnerUsername(
            new Username("testuser")))
        .thenReturn(Optional.of(profile));
    when(userRepository.findByUsername(TEST_USER)).thenReturn(Optional.of(user));

    var result = handler.handle(query("  TestUser ", TEST_USER));

    assertEquals("testuser", result.username());
    assertEquals("owner@example.com", result.email());
  }

  @Test
  void shouldOmitEmailForAnotherUser() {
    when(profileRepository.findProfileWithoutLogicalDeletionByOwnerUsername(any()))
        .thenReturn(Optional.of(profile()));
    User owner = user(AccountStatus.ACTIVE);
    when(userRepository.findByUsername(TEST_USER)).thenReturn(Optional.of(owner));
    var result = handler.handle(query("testuser", OTHER_USER));
    assertNull(result.email());
  }

  @Test
  void shouldFailWhenProfileDoesNotExist() {
    when(userRepository.findByUsername(any())).thenReturn(Optional.of(user(AccountStatus.ACTIVE)));
    when(profileRepository.findProfileWithoutLogicalDeletionByOwnerUsername(any()))
        .thenReturn(Optional.empty());
    assertThrows(ProfileNotFoundException.class, () -> handler.handle(query("missing", TEST_USER)));
  }

  @Test
  void shouldHideProfileWhenAccountIsSuspended() {
    when(userRepository.findByUsername(TEST_USER))
        .thenReturn(Optional.of(user(AccountStatus.SUSPENDED)));

    assertThrows(
        ProfileNotFoundException.class, () -> handler.handle(query("testuser", OTHER_USER)));
    verify(profileRepository, never()).findProfileWithoutLogicalDeletionByOwnerUsername(any());
  }

  @Test
  void shouldRejectUsernameContainingNullCharacterBeforePersistenceLookup() {
    assertThrows(
        InvalidTextInputException.class, () -> handler.handle(query("user\0name", TEST_USER)));
    verify(profileRepository, never()).findProfileWithoutLogicalDeletionByOwnerUsername(any());
  }

  private GetUserProfileQuery query(String username, Username requesterUsername) {
    return GetUserProfileQuery.builder()
        .username(username)
        .requesterUsername(requesterUsername)
        .build();
  }

  private UserProfile profile() {
    return new UserProfile(
        TWO,
        new Username("testuser"),
        new Alias("Test User"),
        new Description("About"),
        UserProfileState.ONLINE,
        "",
        new ProfileMetadata(new CreationDate(Instant.now()), null, null));
  }

  private User user(AccountStatus status) {
    return new User(
        "owner@example.com",
        TEST_USER,
        "hash",
        status,
        PlatformRole.USER,
        Instant.now(),
        null,
        null,
        null,
        null);
  }
}
