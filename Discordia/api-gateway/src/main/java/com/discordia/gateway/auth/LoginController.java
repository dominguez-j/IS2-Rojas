package com.discordia.gateway.auth;

import jakarta.validation.Valid;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.CookieValue;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import reactor.core.publisher.Mono;

/**
 * Endpoints de sesión.
 *
 * <p>Los clientes web se identifican con {@code X-Client: web} o {@code X-Client: backoffice}:
 * reciben el refresh token en cookies HttpOnly independientes en lugar del body. Mobile sigue
 * enviándolo en el body.
 */
@RestController
@RequestMapping("/api/v1")
public class LoginController {

  static final String CLIENT_HEADER = "X-Client";

  private final LoginService loginService;
  private final RefreshTokenCookie refreshTokenCookie;

  public LoginController(LoginService loginService, RefreshTokenCookie refreshTokenCookie) {
    this.loginService = loginService;
    this.refreshTokenCookie = refreshTokenCookie;
  }

  @PostMapping("/auth/login")
  public Mono<ResponseEntity<? extends LoginResult>> login(
      @RequestHeader(name = CLIENT_HEADER, required = false) String client,
      @Valid @RequestBody LoginRequest request) {
    return loginService
        .login(request)
        .<ResponseEntity<? extends LoginResult>>map(
            result ->
                switch (result) {
                  case LoginResponse response -> session(response, client);
                  case TwoFactorChallengeResponse challenge -> noStore().body(challenge);
                });
  }

  @PostMapping("/auth/two-factor")
  public Mono<ResponseEntity<LoginResponse>> twoFactor(
      @RequestHeader(name = CLIENT_HEADER, required = false) String client,
      @Valid @RequestBody TwoFactorLoginRequest request) {
    return loginService.loginWithTwoFactor(request).map(response -> session(response, client));
  }

  @PostMapping("/auth/google")
  public Mono<ResponseEntity<LoginResponse>> google(
      @RequestHeader(name = CLIENT_HEADER, required = false) String client,
      @Valid @RequestBody GoogleLoginRequest request) {
    return loginService
        .loginWithGoogle(request.idToken())
        .map(response -> session(response, client));
  }

  @PostMapping("/auth/pin")
  public Mono<ResponseEntity<LoginResponse>> pin(
      @RequestHeader(name = CLIENT_HEADER, required = false) String client,
      @Valid @RequestBody PinLoginRequest request) {
    return loginService.loginWithPin(request).map(response -> session(response, client));
  }

  @PostMapping("/auth/refresh")
  public Mono<ResponseEntity<LoginResponse>> refresh(
      @RequestHeader(name = CLIENT_HEADER, required = false) String client,
      @CookieValue(name = RefreshTokenCookie.WEB_NAME, required = false) String webCookieToken,
      @CookieValue(name = RefreshTokenCookie.BACKOFFICE_NAME, required = false)
          String backofficeCookieToken,
      @Valid @RequestBody(required = false) RefreshTokenRequest request) {
    return Mono.justOrEmpty(refreshToken(client, webCookieToken, backofficeCookieToken, request))
        .switchIfEmpty(Mono.error(new InvalidRefreshTokenException()))
        .flatMap(loginService::refresh)
        .map(response -> session(response, client));
  }

  @PostMapping("/auth/logout")
  public Mono<ResponseEntity<Void>> logout(
      @RequestHeader(name = CLIENT_HEADER, required = false) String client,
      @CookieValue(name = RefreshTokenCookie.WEB_NAME, required = false) String webCookieToken,
      @CookieValue(name = RefreshTokenCookie.BACKOFFICE_NAME, required = false)
          String backofficeCookieToken,
      @Valid @RequestBody(required = false) RefreshTokenRequest request) {
    return Mono.justOrEmpty(refreshToken(client, webCookieToken, backofficeCookieToken, request))
        .switchIfEmpty(Mono.error(new InvalidRefreshTokenException()))
        .flatMap(loginService::logout)
        .then(
            Mono.fromSupplier(
                () -> {
                  var response =
                      ResponseEntity.noContent().header(HttpHeaders.CACHE_CONTROL, "no-store");
                  if (refreshTokenCookie.supports(client)) {
                    response.header(
                        HttpHeaders.SET_COOKIE, refreshTokenCookie.clear(client).toString());
                  }
                  return response.build();
                }));
  }

  private ResponseEntity<LoginResponse> session(LoginResponse response, String client) {
    ResponseEntity.BodyBuilder builder = noStore();
    LoginResponse body = response;
    if (refreshTokenCookie.supports(client)) {
      var cookie =
          refreshTokenCookie.issue(client, response.refreshToken(), response.refreshExpiresIn());
      builder.header(HttpHeaders.SET_COOKIE, cookie.toString());
      body = response.withoutRefreshToken();
    }
    return builder.body(body);
  }

  private ResponseEntity.BodyBuilder noStore() {
    return ResponseEntity.ok()
        .header(HttpHeaders.CACHE_CONTROL, "no-store")
        .header("Pragma", "no-cache");
  }

  /**
   * El body tiene prioridad (mobile). Cada cookie solo se acepta junto con su {@code X-Client}: un
   * sitio ajeno no puede agregar ese header sin pasar el preflight de CORS, lo que bloquea CSRF.
   */
  private String refreshToken(
      String client,
      String webCookieToken,
      String backofficeCookieToken,
      RefreshTokenRequest request) {
    if (request != null) {
      return request.refreshToken();
    }
    String cookieToken =
        "backoffice".equalsIgnoreCase(client) ? backofficeCookieToken : webCookieToken;
    return refreshTokenCookie.supports(client) && cookieToken != null && !cookieToken.isBlank()
        ? cookieToken
        : null;
  }
}
