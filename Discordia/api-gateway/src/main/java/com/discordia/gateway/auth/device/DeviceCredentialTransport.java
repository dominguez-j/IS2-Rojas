package com.discordia.gateway.auth.device;

import java.time.Duration;
import java.util.List;
import java.util.Optional;
import org.springframework.http.HttpCookie;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseCookie;
import org.springframework.http.server.reactive.ServerHttpRequest;

final class DeviceCredentialTransport {

  static final String PATH = "/api/v1/auth/device";
  static final String WEB_COOKIE = "__discordia_device";
  static final String NATIVE_HEADER = "X-Discordia-Device-Session";

  record Presented(boolean web, Optional<String> credential) {}

  private DeviceCredentialTransport() {}

  static Presented presented(ServerHttpRequest request) {
    var clients = request.getHeaders().getOrDefault("X-Client", List.of());
    if (clients.size() != 1) {
      throw DeviceAccountException.Reason.INVALID_DEVICE_TRANSPORT.failure();
    }
    String client = clients.getFirst();
    boolean web = "web".equalsIgnoreCase(client);
    if ((!web && !"native".equalsIgnoreCase(client))
        || (web && request.getHeaders().getFirst(NATIVE_HEADER) != null)
        || (!web
            && (request.getCookies().containsKey(WEB_COOKIE)
                || request.getHeaders().getFirst(HttpHeaders.ORIGIN) != null))) {
      throw DeviceAccountException.Reason.INVALID_DEVICE_TRANSPORT.failure();
    }
    try {
      return new Presented(web, read(request));
    } catch (IllegalArgumentException error) {
      throw DeviceAccountException.Reason.INVALID_DEVICE_TRANSPORT.failure();
    }
  }

  static Optional<String> read(ServerHttpRequest request) {
    var cookies = request.getCookies().getOrDefault(WEB_COOKIE, List.of());
    var headers = request.getHeaders().getOrDefault(NATIVE_HEADER, List.of());
    if (cookies.size() + headers.size() > 1) {
      throw new IllegalArgumentException("Ambiguous device credential transport");
    }
    return headers.stream()
        .findFirst()
        .or(() -> cookies.stream().map(HttpCookie::getValue).findFirst());
  }

  static ResponseCookie webCookie(String credential, Duration maxAge) {
    return ResponseCookie.from(WEB_COOKIE, credential)
        .httpOnly(true)
        .secure(true)
        .sameSite("Strict")
        .path(PATH)
        .maxAge(maxAge)
        .build();
  }
}
