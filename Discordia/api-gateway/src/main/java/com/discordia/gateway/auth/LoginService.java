package com.discordia.gateway.auth;

import java.util.UUID;
import org.springframework.stereotype.Service;
import reactor.core.publisher.Mono;

@Service
public class LoginService {

  private final IdentityClient identityClient;
  private final AccessTokenService accessTokenService;
  private final RefreshTokenService refreshTokenService;
  private final SessionRevocationService sessionRevocationService;
  private final TwoFactorChallengeService twoFactorChallengeService;

  public LoginService(
      IdentityClient identityClient,
      AccessTokenService accessTokenService,
      RefreshTokenService refreshTokenService,
      SessionRevocationService sessionRevocationService,
      TwoFactorChallengeService twoFactorChallengeService) {
    this.identityClient = identityClient;
    this.accessTokenService = accessTokenService;
    this.refreshTokenService = refreshTokenService;
    this.sessionRevocationService = sessionRevocationService;
    this.twoFactorChallengeService = twoFactorChallengeService;
  }

  /**
   * Con 2FA activo la contraseña correcta no alcanza: se devuelve un desafío en lugar de la sesión.
   * Solo este login lo pide; Google y PIN no pasan por el segundo factor.
   */
  public Mono<LoginResult> login(LoginRequest request) {
    return identityClient
        .verify(request.identifier(), request.password())
        .flatMap(
            verification ->
                verification.twoFactorRequired()
                    ? twoFactorChallengeService.create(verification.user())
                    : createSession(
                        new AuthenticatedSession(verification.user(), UUID.randomUUID())));
  }

  public Mono<LoginResponse> loginWithTwoFactor(TwoFactorLoginRequest request) {
    return twoFactorChallengeService
        .attempt(
            request.challengeToken(),
            user -> identityClient.verifyTwoFactor(user.username(), request.code()))
        .flatMap(
            verification ->
                createSession(new AuthenticatedSession(verification.user(), UUID.randomUUID()))
                    .map(
                        session ->
                            session.withRecoveryCodes(
                                verification.recoveryCodeUsed(),
                                verification.remainingRecoveryCodes())));
  }

  public Mono<LoginResponse> loginWithGoogle(String idToken) {
    return identityClient
        .verifyFederated("google", idToken)
        .map(user -> new AuthenticatedSession(user, UUID.randomUUID()))
        .flatMap(this::createSession);
  }

  public Mono<LoginResponse> loginWithPin(PinLoginRequest request) {
    return identityClient
        .verifyPin(request.deviceId(), request.deviceSecret(), request.pin())
        .map(user -> new AuthenticatedSession(user, UUID.randomUUID()))
        .flatMap(this::createSession);
  }

  public Mono<LoginResponse> refresh(String refreshToken) {
    return refreshTokenService.rotate(refreshToken).flatMap(this::createSession);
  }

  public Mono<Void> logout(String refreshToken) {
    return refreshTokenService
        .revoke(refreshToken)
        .flatMap(session -> sessionRevocationService.revoke(session.sessionId()));
  }

  private Mono<LoginResponse> createSession(AuthenticatedSession session) {
    VerifiedUser user = session.user();
    if (user == null) {
      return Mono.error(new IdentityServiceUnavailableException(null));
    }
    return refreshTokenService
        .issue(session)
        .map(
            refreshToken ->
                new LoginResponse(
                    accessTokenService.issue(session),
                    refreshToken,
                    "Bearer",
                    accessTokenService.ttlSeconds(),
                    refreshTokenService.ttlSeconds()));
  }
}
