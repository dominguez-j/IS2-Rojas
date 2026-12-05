package com.discordia.gateway.security;

import java.util.List;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.web.server.ServerHttpSecurity;
import org.springframework.security.oauth2.server.resource.authentication.JwtGrantedAuthoritiesConverter;
import org.springframework.security.oauth2.server.resource.authentication.ReactiveJwtAuthenticationConverter;
import org.springframework.security.oauth2.server.resource.authentication.ReactiveJwtGrantedAuthoritiesConverterAdapter;
import org.springframework.security.oauth2.server.resource.web.server.authentication.ServerBearerTokenAuthenticationConverter;
import org.springframework.security.web.server.SecurityWebFilterChain;
import org.springframework.security.web.server.authentication.ServerAuthenticationConverter;
import org.springframework.security.web.server.context.NoOpServerSecurityContextRepository;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.reactive.CorsConfigurationSource;
import org.springframework.web.cors.reactive.UrlBasedCorsConfigurationSource;

@Configuration
public class SecurityConfiguration {

  @Bean
  SecurityWebFilterChain securityWebFilterChain(
      ServerHttpSecurity http,
      CorsConfigurationSource corsConfigurationSource,
      @Value("${ACCOUNT_SWITCHER_ENABLED:false}") boolean accountSwitcherEnabled) {
    return http.csrf(ServerHttpSecurity.CsrfSpec::disable)
        .cors(cors -> cors.configurationSource(corsConfigurationSource))
        .securityContextRepository(NoOpServerSecurityContextRepository.getInstance())
        .authorizeExchange(
            exchanges -> {
              if (accountSwitcherEnabled) {
                exchanges
                    .pathMatchers(HttpMethod.GET, "/api/v1/auth/device/accounts")
                    .permitAll()
                    .pathMatchers(HttpMethod.DELETE, "/api/v1/auth/device/accounts/{username}")
                    .permitAll()
                    .pathMatchers(
                        HttpMethod.POST,
                        "/api/v1/auth/device",
                        "/api/v1/auth/device/accounts/login",
                        "/api/v1/auth/device/accounts/google",
                        "/api/v1/auth/device/accounts/pin",
                        "/api/v1/auth/device/accounts/two-factor",
                        "/api/v1/auth/device/accounts/{username}/refresh")
                    .permitAll();
              }
              exchanges
                  .pathMatchers("/livez", "/readyz")
                  .permitAll()
                  .pathMatchers(
                      HttpMethod.POST,
                      "/api/v1/auth/login",
                      "/api/v1/auth/google",
                      "/api/v1/auth/pin",
                      "/api/v1/auth/two-factor",
                      "/api/v1/auth/refresh",
                      "/api/v1/auth/logout")
                  .permitAll()
                  .pathMatchers(HttpMethod.POST, "/api/v1/users", "/api/v1/users/")
                  .permitAll()
                  .pathMatchers(
                      HttpMethod.POST,
                      "/api/v1/users/password-recovery-requests",
                      "/api/v1/users/password-resets")
                  .permitAll()
                  // Lo llama Mercado Pago, sin JWT; payments-service valida la firma.
                  .pathMatchers(HttpMethod.POST, "/api/v1/points/webhooks/mercadopago")
                  .permitAll()
                  // Lo llama LiveKit Cloud, sin JWT; voice-service valida la firma de LiveKit.
                  .pathMatchers(HttpMethod.POST, "/api/v1/voice/livekit/webhook")
                  .permitAll()
                  .pathMatchers(HttpMethod.GET, "/notifications/openapi.json")
                  .permitAll()
                  .pathMatchers(
                      "/v3/api-docs/**",
                      "/swagger-ui/**",
                      "/swagger-ui.html",
                      "/users/v3/api-docs/**",
                      "/servers/v3/api-docs/**",
                      "/messaging/openapi.json",
                      "/payments/openapi.json")
                  .permitAll()
                  .pathMatchers("/api/v1/admin/**")
                  .hasRole("STAFF")
                  .anyExchange()
                  .authenticated();
            })
        .httpBasic(ServerHttpSecurity.HttpBasicSpec::disable)
        .formLogin(ServerHttpSecurity.FormLoginSpec::disable)
        .oauth2ResourceServer(
            oauth2 ->
                oauth2
                    .bearerTokenConverter(bearerTokenConverter())
                    .jwt(jwt -> jwt.jwtAuthenticationConverter(jwtAuthenticationConverter())))
        .build();
  }

  /**
   * El navegador no permite headers en un WebSocket, así que el handshake acepta el access token
   * como parámetro de query `access_token` únicamente en `/api/v1/ws`. El resto de las rutas siguen
   * exigiendo el header `Authorization`, para no exponer tokens en URLs de la API.
   */
  private ServerAuthenticationConverter bearerTokenConverter() {
    var queryConverter = new ServerBearerTokenAuthenticationConverter();
    queryConverter.setAllowUriQueryParameter(true);
    var headerConverter = new ServerBearerTokenAuthenticationConverter();
    return exchange ->
        ("/api/v1/ws".equals(exchange.getRequest().getPath().value())
                ? queryConverter
                : headerConverter)
            .convert(exchange);
  }

  private ReactiveJwtAuthenticationConverter jwtAuthenticationConverter() {
    var authorities = new JwtGrantedAuthoritiesConverter();
    authorities.setAuthoritiesClaimName("roles");
    authorities.setAuthorityPrefix("ROLE_");
    var converter = new ReactiveJwtAuthenticationConverter();
    converter.setJwtGrantedAuthoritiesConverter(
        new ReactiveJwtGrantedAuthoritiesConverterAdapter(authorities));
    return converter;
  }

  @Bean
  CorsConfigurationSource corsConfigurationSource(
      @Value("${CORS_ALLOWED_ORIGINS:http://localhost:8081,http://localhost:5173}")
          List<String> allowedOrigins) {
    var configuration = new CorsConfiguration();
    configuration.setAllowedOrigins(allowedOrigins);
    configuration.setAllowedMethods(List.of("GET", "POST", "PUT", "PATCH", "DELETE", "OPTIONS"));
    configuration.setAllowedHeaders(
        List.of("Authorization", "Content-Type", "X-Client", "Idempotency-Key", "If-Match"));
    configuration.setExposedHeaders(List.of("X-RateLimit-Remaining", "ETag", "X-Request-Id"));
    // Necesario para que el navegador envíe/acepte la cookie del refresh token entre orígenes
    // (por ejemplo localhost:8081 -> localhost:8080). Los orígenes son explícitos, nunca "*".
    configuration.setAllowCredentials(true);
    configuration.setMaxAge(3600L);

    var source = new UrlBasedCorsConfigurationSource();
    source.registerCorsConfiguration("/**", configuration);
    return source;
  }
}
