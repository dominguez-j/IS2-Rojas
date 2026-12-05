package com.discordia.gateway.auth.device;

import static com.discordia.gateway.auth.device.DeviceAccountException.Reason.*;

import com.discordia.gateway.auth.AccessTokenService;
import com.discordia.gateway.auth.AuthenticatedSession;
import com.discordia.gateway.auth.IdentityClient;
import com.discordia.gateway.auth.LoginRequest;
import com.discordia.gateway.auth.PinLoginRequest;
import com.discordia.gateway.auth.TwoFactorChallengeService;
import com.discordia.gateway.auth.TwoFactorLoginRequest;
import com.discordia.gateway.auth.VerifiedUser;
import com.fasterxml.jackson.annotation.JsonInclude;
import java.time.Duration;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.TimeoutException;
import java.util.regex.Pattern;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.dao.DataAccessException;
import org.springframework.stereotype.Service;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

@Service
@ConditionalOnProperty(name = "ACCOUNT_SWITCHER_ENABLED", havingValue = "true")
class DeviceAccountSessionService {

  private static final Pattern USERNAME = Pattern.compile("[a-z0-9._-]{3,22}");
  private static final int LIST_CONCURRENCY = 5;

  enum SessionState {
    ready,
    reauth_required,
    removing
  }

  record Account(String username, SessionState sessionState) {}

  @JsonInclude(JsonInclude.Include.NON_NULL)
  record Accounts(int accountLimit, List<Account> accounts, String deviceCredential) {
    @Override
    public String toString() {
      return "Accounts[accountLimit=" + accountLimit + ", count=" + accounts.size() + "]";
    }
  }

  @JsonInclude(JsonInclude.Include.NON_NULL)
  record Access(
      String username,
      String accessToken,
      long expiresIn,
      Boolean recoveryCodeUsed,
      Integer remainingRecoveryCodes) {
    @Override
    public String toString() {
      return "Access[username=" + username + ", expiresIn=" + expiresIn + "]";
    }
  }

  private final DeviceAccountsRepository accounts;
  private final DeviceCredentialService credentials;
  private final LinkedDeviceSessions sessions;
  private final IdentityClient identity;
  private final TwoFactorChallengeService twoFactor;
  private final AccessTokenService accessTokens;
  private final Duration timeout;

  DeviceAccountSessionService(
      DeviceAccountsRepository accounts,
      DeviceCredentialService credentials,
      LinkedDeviceSessions sessions,
      IdentityClient identity,
      TwoFactorChallengeService twoFactor,
      AccessTokenService accessTokens,
      @Value("${DEVICE_ACCOUNTS_IO_TIMEOUT:PT2S}") Duration timeout) {
    this.accounts = accounts;
    this.credentials = credentials;
    this.sessions = sessions;
    this.identity = identity;
    this.twoFactor = twoFactor;
    this.accessTokens = accessTokens;
    this.timeout = timeout;
  }

  Mono<DeviceCredentialService.IssuedDevice> create() {
    return bounded(credentials.issue());
  }

  Mono<DeviceAccountsRepository.Installation> resolve(String credential) {
    return bounded(credentials.resolve(credential))
        .switchIfEmpty(Mono.error(DEVICE_SESSION_REQUIRED::failure));
  }

  Mono<DeviceAccountsRepository.Installation> extend(UUID installation) {
    return bounded(credentials.extend(installation))
        .switchIfEmpty(Mono.error(DEVICE_SESSION_REQUIRED::failure));
  }

  Accounts empty(String credential) {
    return new Accounts(accountLimit(), List.of(), credential);
  }

  int accountLimit() {
    return accounts.accountLimit();
  }

  Mono<Accounts> list(UUID installation) {
    return bounded(accounts.list(installation).collectList())
        .flatMapMany(Flux::fromIterable)
        .flatMapSequential(this::state, LIST_CONCURRENCY)
        .collectList()
        .map(rows -> new Accounts(accountLimit(), rows, null));
  }

  private Mono<Account> state(DeviceAccountsRepository.Binding binding) {
    if (binding.state() == DeviceAccountsRepository.State.REMOVING) {
      return Mono.just(new Account(binding.username(), SessionState.removing));
    }
    return bounded(sessions.lookup(binding.username(), binding.sid(), false))
        .hasElement()
        .map(
            active ->
                new Account(
                    binding.username(),
                    active ? SessionState.ready : SessionState.reauth_required));
  }

  Mono<Object> login(UUID installation, LoginRequest request, String expected) {
    return identity
        .verify(request.identifier(), request.password())
        .flatMap(
            verification -> {
              VerifiedUser user = verification.user();
              requireIdentity(user, expected);
              return verification.twoFactorRequired()
                  ? twoFactor.createForDevice(user, installation, expected == null)
                  : link(installation, user, expected == null);
            });
  }

  Mono<Access> google(UUID installation, String token, String expected) {
    return identity
        .verifyFederated("google", token)
        .flatMap(
            user -> {
              requireIdentity(user, expected);
              return link(installation, user, expected == null);
            });
  }

  Mono<Access> pin(UUID installation, PinLoginRequest request, String expected) {
    return identity
        .verifyPin(request.deviceId(), request.deviceSecret(), request.pin())
        .flatMap(
            user -> {
              requireIdentity(user, expected);
              return link(installation, user, expected == null);
            });
  }

  Mono<Access> twoFactor(UUID installation, TwoFactorLoginRequest request) {
    return twoFactor
        .attemptForDevice(
            installation,
            request.challengeToken(),
            challenge ->
                identity
                    .verifyTwoFactor(challenge.user().username(), request.code())
                    .map(verification -> new CompletedChallenge(challenge, verification)))
        .flatMap(
            completed -> {
              var verification = completed.verification();
              requireIdentity(verification.user(), completed.challenge().user().username());
              return link(installation, verification.user(), completed.challenge().allowCreate())
                  .map(
                      access ->
                          new Access(
                              access.username(),
                              access.accessToken(),
                              access.expiresIn(),
                              verification.recoveryCodeUsed(),
                              verification.remainingRecoveryCodes()));
            });
  }

  Mono<Access> refresh(UUID installation, String username) {
    validateUsername(username);
    return bounded(
            accounts.withLinkedBinding(
                installation,
                username,
                binding ->
                    sessions
                        .lookup(username, binding.sid(), true)
                        .switchIfEmpty(Mono.error(REAUTH_REQUIRED::failure))))
        .map(session -> access(session, installation));
  }

  private Mono<Access> link(UUID installation, VerifiedUser user, boolean allowCreate) {
    validateUsername(user.username());
    var session = new AuthenticatedSession(user, UUID.randomUUID());
    // A password-change event that arrives during these writes invalidates the generation.
    return bounded(sessions.generation(user.username()))
        .flatMap(
            generation ->
                bounded(
                        accounts.saveBinding(
                            installation,
                            user.username(),
                            session.sessionId(),
                            allowCreate,
                            previous -> sessions.revoke(previous.username(), previous.sid())))
                    .flatMap(
                        result ->
                            switch (result) {
                              case SAVED ->
                                  bounded(
                                          accounts.withLinkedBinding(
                                              installation,
                                              user.username(),
                                              current ->
                                                  current.sid().equals(session.sessionId())
                                                      ? sessions
                                                          .issue(session, generation)
                                                          .filter(Boolean::booleanValue)
                                                          .switchIfEmpty(
                                                              Mono.error(REAUTH_REQUIRED::failure))
                                                      : Mono.error(REAUTH_REQUIRED::failure)))
                                      .map(ignored -> access(session, installation));
                              case INSTALLATION_UNAVAILABLE ->
                                  Mono.error(DEVICE_SESSION_REQUIRED::failure);
                              case ACCOUNT_NOT_LINKED -> Mono.error(ACCOUNT_NOT_LINKED::failure);
                              case ACCOUNT_LIMIT_REACHED ->
                                  Mono.error(ACCOUNT_LIMIT_REACHED::failure);
                              case ACCOUNT_REMOVING -> Mono.error(ACCOUNT_REMOVING::failure);
                            }));
  }

  private void requireIdentity(VerifiedUser user, String expected) {
    if (expected != null) {
      validateUsername(expected);
      if (!user.username().equals(expected)) {
        throw ACCOUNT_IDENTITY_MISMATCH.failure();
      }
    }
  }

  static void validateUsername(String username) {
    if (!USERNAME.matcher(username).matches()) {
      throw INVALID_ACCOUNT_USERNAME.failure();
    }
  }

  private Access access(AuthenticatedSession session, UUID installation) {
    return new Access(
        session.user().username(),
        accessTokens.issueLinked(session, installation),
        accessTokens.ttlSeconds(),
        null,
        null);
  }

  private <T> Mono<T> bounded(Mono<T> operation) {
    return operation
        .timeout(timeout)
        .onErrorMap(
            error -> error instanceof DataAccessException || error instanceof TimeoutException,
            error -> DEVICE_AUTH_UNAVAILABLE.failure());
  }

  private record CompletedChallenge(
      TwoFactorChallengeService.DeviceChallenge challenge,
      com.discordia.gateway.auth.TwoFactorVerification verification) {}
}
