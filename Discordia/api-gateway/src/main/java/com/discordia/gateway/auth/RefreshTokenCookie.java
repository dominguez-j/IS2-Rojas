package com.discordia.gateway.auth;

import java.time.Duration;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.ResponseCookie;
import org.springframework.stereotype.Component;

/**
 * Cookie HttpOnly que transporta el refresh token para el cliente web.
 *
 * <p>La aplicación web usa {@code __session} porque Firebase Hosting descarta cualquier otro nombre
 * al reenviar requests a Cloud Run. El backoffice usa una cookie separada para que ambas sesiones
 * puedan coexistir. Path {@code /api/v1/auth} limita su envío a los endpoints de sesión.
 */
@Component
public class RefreshTokenCookie {

  public static final String WEB_NAME = "__session";
  public static final String BACKOFFICE_NAME = "__backoffice_session";
  private static final String PATH = "/api/v1/auth";

  private final boolean secure;

  public RefreshTokenCookie(@Value("${AUTH_COOKIE_SECURE:true}") boolean secure) {
    this.secure = secure;
  }

  public ResponseCookie issue(String client, String refreshToken, long maxAgeSeconds) {
    return build(nameFor(client), refreshToken, Duration.ofSeconds(maxAgeSeconds));
  }

  public ResponseCookie clear(String client) {
    return build(nameFor(client), "", Duration.ZERO);
  }

  public boolean supports(String client) {
    return "web".equalsIgnoreCase(client) || "backoffice".equalsIgnoreCase(client);
  }

  private String nameFor(String client) {
    return "backoffice".equalsIgnoreCase(client) ? BACKOFFICE_NAME : WEB_NAME;
  }

  private ResponseCookie build(String name, String value, Duration maxAge) {
    return ResponseCookie.from(name, value)
        .httpOnly(true)
        .secure(secure)
        .sameSite("Strict")
        .path(PATH)
        .maxAge(maxAge)
        .build();
  }
}
