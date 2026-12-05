package com.discordia.user.application.usecase;

import com.discordia.user.application.command.FederatedLoginCommand;
import com.discordia.user.application.command.createprofile.CreateUserProfileCommand;
import com.discordia.user.application.command.createprofile.CreateUserProfileCommandHandler;
import com.discordia.user.application.port.in.FederatedLoginUseCase;
import com.discordia.user.application.port.out.FederatedIdentityProviderPort;
import com.discordia.user.application.port.out.FederatedIdentityRepositoryPort;
import com.discordia.user.application.port.out.UserRepositoryPort;
import com.discordia.user.application.result.FederatedUserInfo;
import com.discordia.user.application.result.VerifiedIdentity;
import com.discordia.user.domain.exception.FederatedEmailNotVerifiedException;
import com.discordia.user.domain.exception.InvalidFederatedIdentityException;
import com.discordia.user.domain.model.AccountStatus;
import com.discordia.user.domain.model.FederatedIdentity;
import com.discordia.user.domain.model.User;
import com.discordia.user.domain.model.valueObject.Email;
import com.discordia.user.domain.model.valueObject.Provider;
import com.discordia.user.domain.model.valueObject.Username;
import com.discordia.user.domain.policy.FederatedUsernamePolicy;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Optional;

public class FederatedLoginService implements FederatedLoginUseCase {

  private final FederatedIdentityProviderPort providerPort;
  private final FederatedIdentityRepositoryPort identityRepository;
  private final UserRepositoryPort userRepository;
  private final CreateUserProfileCommandHandler createProfile;

  public FederatedLoginService(
      FederatedIdentityProviderPort providerPort,
      FederatedIdentityRepositoryPort identityRepository,
      UserRepositoryPort userRepository,
      CreateUserProfileCommandHandler createProfile) {
    this.providerPort = providerPort;
    this.identityRepository = identityRepository;
    this.userRepository = userRepository;
    this.createProfile = createProfile;
  }

  @Override
  public VerifiedIdentity execute(FederatedLoginCommand command) {
    FederatedUserInfo info = providerPort.verify(command.provider(), command.idToken());
    if (!info.emailVerified()) {
      throw new FederatedEmailNotVerifiedException("The provider email is not verified");
    }

    Provider provider = new Provider(info.provider());
    Optional<FederatedIdentity> linked =
        identityRepository.findByProviderAndSubject(provider, info.subject());
    if (linked.isPresent()) {
      return resolveLinkedUser(linked.get());
    }

    String email = new Email(info.email()).value();
    User user =
        userRepository
            .findByEmail(email)
            .map(existing -> linkExistingUser(existing, provider, info.subject(), email))
            .orElseGet(() -> createFederatedUser(email, provider, info.subject()));

    ensureActive(user);
    return new VerifiedIdentity(user.username(), user.platformRole());
  }

  private VerifiedIdentity resolveLinkedUser(FederatedIdentity identity) {
    User user =
        userRepository
            .findByUsername(identity.username())
            .orElseThrow(
                () -> new InvalidFederatedIdentityException("The linked account no longer exists"));
    ensureActive(user);
    return new VerifiedIdentity(user.username(), user.platformRole());
  }

  private User linkExistingUser(User user, Provider provider, String subject, String email) {
    User account = user;
    if (user.deletedAt() != null) {
      account = reactivate(user);
    }
    identityRepository.save(FederatedIdentity.link(account.username(), provider, subject, email));
    return account;
  }

  private User createFederatedUser(String email, Provider provider, String subject) {
    String username = resolveUsername(email);
    User newUser = new User(email, new Username(username), null, now(), null, null, null, null);
    User saved = userRepository.create(newUser);
    createProfile.handle(
        CreateUserProfileCommand.builder()
            .username(saved.username().value())
            .createdAt(saved.createdAt())
            .build());
    identityRepository.save(FederatedIdentity.link(saved.username(), provider, subject, email));
    return saved;
  }

  private User reactivate(User user) {
    return userRepository.save(
        new User(
            user.email(),
            user.username(),
            user.password(),
            user.createdAt(),
            null,
            null,
            null,
            null));
  }

  private String resolveUsername(String email) {
    List<String> candidates = FederatedUsernamePolicy.candidates(email);
    return candidates.stream()
        .filter(candidate -> userRepository.findByUsername(new Username(candidate)).isEmpty())
        .findFirst()
        .orElseThrow(
            () -> new InvalidFederatedIdentityException("Unable to generate a unique username"));
  }

  private Instant now() {
    return Instant.now().truncatedTo(ChronoUnit.MICROS);
  }

  private void ensureActive(User user) {
    if (user.accountStatus() != AccountStatus.ACTIVE) {
      throw new InvalidFederatedIdentityException("The account is not active");
    }
  }
}
