package com.discordia.user.security;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.regex.Pattern;
import org.jspecify.annotations.NonNull;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * Protege los endpoints internos consumidos por otros servicios con el secreto compartido. Es
 * independiente del filtro de identidad del gateway: ese valida credenciales de login, este
 * autoriza llamadas entre microservicios.
 */
@Component
class InternalServiceAuthenticationFilter extends OncePerRequestFilter {

  private static final String AUTHORIZATION_SCHEME = "Internal ";
  private static final Pattern INTERNAL_USER_PATH =
      Pattern.compile("^/internal/users/(?:[^/]+/(?:exists|presence-state)|dm-policy)$");

  private final byte[] expectedCredential;

  InternalServiceAuthenticationFilter(
      @Value("${INTERNAL_SERVICE_SECRET}") String internalServiceSecret) {
    byte[] secret = internalServiceSecret.getBytes(StandardCharsets.UTF_8);
    if (secret.length < 32) {
      throw new IllegalArgumentException("INTERNAL_SERVICE_SECRET debe tener al menos 32 bytes");
    }
    this.expectedCredential =
        (AUTHORIZATION_SCHEME + internalServiceSecret).getBytes(StandardCharsets.UTF_8);
  }

  @Override
  protected boolean shouldNotFilter(HttpServletRequest request) {
    return !HttpMethod.GET.matches(request.getMethod())
        || !INTERNAL_USER_PATH.matcher(request.getRequestURI()).matches();
  }

  @Override
  protected void doFilterInternal(
      HttpServletRequest request,
      @NonNull HttpServletResponse response,
      @NonNull FilterChain filterChain)
      throws ServletException, IOException {
    String supplied = request.getHeader(HttpHeaders.AUTHORIZATION);
    byte[] suppliedCredential =
        supplied == null ? new byte[0] : supplied.getBytes(StandardCharsets.UTF_8);
    if (!MessageDigest.isEqual(expectedCredential, suppliedCredential)) {
      response.sendError(HttpStatus.UNAUTHORIZED.value());
      return;
    }
    filterChain.doFilter(request, response);
  }
}
