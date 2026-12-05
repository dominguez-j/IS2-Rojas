package com.discordia.user.application.usecase;

import static com.discordia.user.TestUsernames.TEST_USER;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.*;

import com.discordia.user.application.command.FederatedLoginCommand;
import com.discordia.user.application.command.createprofile.CreateUserProfileCommand;
import com.discordia.user.application.command.createprofile.CreateUserProfileCommandHandler;
import com.discordia.user.application.port.out.FederatedIdentityProviderPort;
import com.discordia.user.application.port.out.FederatedIdentityRepositoryPort;
import com.discordia.user.application.port.out.UserRepositoryPort;
import com.discordia.user.application.result.FederatedUserInfo;
import com.discordia.user.application.result.VerifiedIdentity;
import com.discordia.user.domain.exception.FederatedEmailNotVerifiedException;
import com.discordia.user.domain.exception.FederatedProviderUnavailableException;
import com.discordia.user.domain.model.FederatedIdentity;
import com.discordia.user.domain.model.User;
import com.discordia.user.domain.model.valueObject.Provider;
import com.discordia.user.domain.model.valueObject.Username;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class FederatedLoginServiceTest {

  private static final String SUBJECT = "google-sub";
  private static final String EMAIL = "new@example.com";

  private FederatedIdentityProviderPort providerPort;
  private FederatedIdentityRepositoryPort identityRepository;
  private UserRepositoryPort userRepository;
  private CreateUserProfileCommandHandler createProfile;
  private FederatedLoginService service;

  @BeforeEach
  void setUp() {
    providerPort = mock(FederatedIdentityProviderPort.class);
    identityRepository = mock(FederatedIdentityRepositoryPort.class);
    userRepository = mock(UserRepositoryPort.class);
    createProfile = mock(CreateUserProfileCommandHandler.class);
    service =
        new FederatedLoginService(providerPort, identityRepository, userRepository, createProfile);
  }

  @Test
  void shouldCreateAccountWhenThereIsNoMatch() {
    when(providerPort.verify("google", "id-token"))
        .thenReturn(new FederatedUserInfo("google", SUBJECT, EMAIL, true));
    when(identityRepository.findByProviderAndSubject(Provider.GOOGLE, SUBJECT))
        .thenReturn(Optional.empty());
    when(userRepository.findByEmail(EMAIL)).thenReturn(Optional.empty());
    when(userRepository.findByUsername(new Username("new"))).thenReturn(Optional.empty());
    when(userRepository.create(any(User.class)))
        .thenAnswer(invocation -> invocation.getArgument(0));

    VerifiedIdentity result = service.execute(new FederatedLoginCommand("google", "id-token"));

    assertEquals(new Username("new"), result.username());
    verify(userRepository).create(any(User.class));
    verify(userRepository, never()).save(any(User.class));
    verify(createProfile).handle(any(CreateUserProfileCommand.class));
    verify(identityRepository).save(any(FederatedIdentity.class));
  }

  @Test
  void shouldLinkIdentityToExistingAccountWithSameEmail() {
    User existing = activeUser(EMAIL, "new", "hashed");
    when(providerPort.verify("google", "id-token"))
        .thenReturn(new FederatedUserInfo("google", SUBJECT, EMAIL, true));
    when(identityRepository.findByProviderAndSubject(Provider.GOOGLE, SUBJECT))
        .thenReturn(Optional.empty());
    when(userRepository.findByEmail(EMAIL)).thenReturn(Optional.of(existing));

    VerifiedIdentity result = service.execute(new FederatedLoginCommand("google", "id-token"));

    assertEquals(new Username("new"), result.username());
    verify(userRepository, never()).save(any(User.class));
    verify(identityRepository)
        .save(argThat(identity -> identity.username().equals(existing.username())));
  }

  @Test
  void shouldReturnLinkedAccountWhenIdentityAlreadyExists() {
    User existing = activeUser(EMAIL, "new", null);
    FederatedIdentity identity =
        FederatedIdentity.link(existing.username(), Provider.GOOGLE, SUBJECT, EMAIL);
    when(providerPort.verify("google", "id-token"))
        .thenReturn(new FederatedUserInfo("google", SUBJECT, EMAIL, true));
    when(identityRepository.findByProviderAndSubject(Provider.GOOGLE, SUBJECT))
        .thenReturn(Optional.of(identity));
    when(userRepository.findByUsername(existing.username())).thenReturn(Optional.of(existing));

    VerifiedIdentity result = service.execute(new FederatedLoginCommand("google", "id-token"));

    assertEquals(existing.username(), result.username());
    verify(userRepository, never()).save(any(User.class));
    verify(identityRepository, never()).save(any(FederatedIdentity.class));
  }

  @Test
  void shouldReactivateDeletedAccountOnLink() {
    User deleted =
        new User(EMAIL, new Username("new"), "hashed", now(), null, null, now(), TEST_USER);
    when(providerPort.verify("google", "id-token"))
        .thenReturn(new FederatedUserInfo("google", SUBJECT, EMAIL, true));
    when(identityRepository.findByProviderAndSubject(Provider.GOOGLE, SUBJECT))
        .thenReturn(Optional.empty());
    when(userRepository.findByEmail(EMAIL)).thenReturn(Optional.of(deleted));
    when(userRepository.save(any(User.class))).thenAnswer(invocation -> invocation.getArgument(0));

    VerifiedIdentity result = service.execute(new FederatedLoginCommand("google", "id-token"));

    assertEquals(deleted.username(), result.username());
    verify(userRepository).save(argThat(user -> user.deletedAt() == null));
    verify(userRepository, never()).create(any(User.class));
    verify(identityRepository).save(any(FederatedIdentity.class));
  }

  @Test
  void shouldRejectUnverifiedEmail() {
    when(providerPort.verify("google", "id-token"))
        .thenReturn(new FederatedUserInfo("google", SUBJECT, EMAIL, false));

    assertThrows(
        FederatedEmailNotVerifiedException.class,
        () -> service.execute(new FederatedLoginCommand("google", "id-token")));
    verifyNoInteractions(identityRepository, userRepository);
  }

  @Test
  void shouldPropagateProviderUnavailable() {
    when(providerPort.verify(anyString(), anyString()))
        .thenThrow(new FederatedProviderUnavailableException("down", null));

    assertThrows(
        FederatedProviderUnavailableException.class,
        () -> service.execute(new FederatedLoginCommand("google", "id-token")));
    verifyNoInteractions(identityRepository, userRepository);
  }

  private User activeUser(String email, String username, String password) {
    return new User(email, new Username(username), password, now(), null, null, null, null);
  }

  private Instant now() {
    return Instant.now().truncatedTo(ChronoUnit.MICROS);
  }
}
