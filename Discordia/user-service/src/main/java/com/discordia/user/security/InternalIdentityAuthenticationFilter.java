package com.discordia.user.security;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import org.jspecify.annotations.NonNull;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

@Component
class InternalIdentityAuthenticationFilter extends OncePerRequestFilter {

  private static final String AUTHORIZATION_SCHEME = "Internal ";
  private static final String INTERNAL_PATH = "/internal/identity/verify";
  private static final String FEDERATED_PATH = "/internal/identity/federated";
  private static final String PIN_PATH = "/internal/identity/pin";
  private static final String TWO_FACTOR_PATH = "/internal/identity/two-factor";

  private final byte[] expectedCredential;

  InternalIdentityAuthenticationFilter(
      @Value("${INTERNAL_IDENTITY_SECRET}") String internalIdentitySecret) {
    byte[] secret = internalIdentitySecret.getBytes(StandardCharsets.UTF_8);
    if (secret.length < 32) {
      throw new IllegalArgumentException("INTERNAL_IDENTITY_SECRET debe tener al menos 32 bytes");
    }
    this.expectedCredential =
        (AUTHORIZATION_SCHEME + internalIdentitySecret).getBytes(StandardCharsets.UTF_8);
  }

  @Override
  protected boolean shouldNotFilter(HttpServletRequest request) {
    return !HttpMethod.POST.matches(request.getMethod())
        || !(INTERNAL_PATH.equals(request.getRequestURI())
            || FEDERATED_PATH.equals(request.getRequestURI())
            || PIN_PATH.equals(request.getRequestURI())
            || TWO_FACTOR_PATH.equals(request.getRequestURI()));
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
