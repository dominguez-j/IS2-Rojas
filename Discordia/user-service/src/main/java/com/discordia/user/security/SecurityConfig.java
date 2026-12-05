package com.discordia.user.security;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationConverter;
import org.springframework.security.oauth2.server.resource.authentication.JwtGrantedAuthoritiesConverter;
import org.springframework.security.oauth2.server.resource.web.authentication.BearerTokenAuthenticationFilter;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.CorsConfigurationSource;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;

@Configuration
public class SecurityConfig {

  @Bean
  FilterRegistrationBean<InternalIdentityAuthenticationFilter> disableServletRegistration(
      InternalIdentityAuthenticationFilter filter) {
    var registration = new FilterRegistrationBean<>(filter);
    registration.setEnabled(false);
    return registration;
  }

  @Bean
  FilterRegistrationBean<InternalServiceAuthenticationFilter>
      disableInternalServiceServletRegistration(InternalServiceAuthenticationFilter filter) {
    var registration = new FilterRegistrationBean<>(filter);
    registration.setEnabled(false);
    return registration;
  }

  @Bean
  SecurityFilterChain securityFilterChain(
      HttpSecurity http,
      InternalIdentityAuthenticationFilter internalIdentityAuthenticationFilter,
      InternalServiceAuthenticationFilter internalServiceAuthenticationFilter,
      CorsConfigurationSource corsConfigurationSource,
      @Value("${avatar-local.enabled:false}") boolean localAvatarEnabled)
      throws Exception {
    List<String> publicPaths =
        new ArrayList<>(
            List.of(
                "/livez",
                "/readyz",
                "/v3/api-docs/**",
                "/swagger-ui/**",
                "/swagger-ui.html",
                "/internal/identity/verify",
                "/internal/identity/federated",
                "/internal/identity/pin",
                "/internal/identity/two-factor",
                "/internal/users/*/exists",
                "/internal/users/*/presence-state",
                "/internal/users/dm-policy",
                "/error"));
    if (localAvatarEnabled) {
      publicPaths.add("/api/v1/users/profiles/local-avatars/**");
    }
    return http.csrf(AbstractHttpConfigurer::disable)
        .cors(cors -> cors.configurationSource(corsConfigurationSource))
        .sessionManagement(
            session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
        .authorizeHttpRequests(
            requests ->
                requests
                    .requestMatchers(publicPaths.toArray(String[]::new))
                    .permitAll()
                    .requestMatchers(HttpMethod.POST, "/api/v1/users/", "/api/v1/users")
                    .permitAll()
                    .requestMatchers(
                        HttpMethod.POST,
                        "/api/v1/users/password-recovery-requests",
                        "/api/v1/users/password-resets")
                    .permitAll()
                    .requestMatchers("/api/v1/admin/**")
                    .hasRole("STAFF")
                    .anyRequest()
                    .authenticated())
        .oauth2ResourceServer(
            oauth2 ->
                oauth2.jwt(jwt -> jwt.jwtAuthenticationConverter(jwtAuthenticationConverter())))
        .addFilterBefore(
            internalIdentityAuthenticationFilter, BearerTokenAuthenticationFilter.class)
        .addFilterBefore(internalServiceAuthenticationFilter, BearerTokenAuthenticationFilter.class)
        .build();
  }

  @Bean
  CorsConfigurationSource corsConfigurationSource(
      @Value("${avatar-local.cors-origins:}") String allowedOrigins) {
    var configuration = new CorsConfiguration();
    var origins =
        Arrays.stream(allowedOrigins.split(","))
            .map(String::trim)
            .filter(origin -> !origin.isEmpty())
            .toList();
    configuration.setAllowedOrigins(origins);
    configuration.setAllowedMethods(List.of("GET", "PUT", "OPTIONS"));
    configuration.setAllowedHeaders(List.of("*"));
    configuration.setMaxAge(3600L);
    var source = new UrlBasedCorsConfigurationSource();
    source.registerCorsConfiguration("/api/v1/users/profiles/local-avatars/**", configuration);
    return source;
  }

  private JwtAuthenticationConverter jwtAuthenticationConverter() {
    var authorities = new JwtGrantedAuthoritiesConverter();
    authorities.setAuthoritiesClaimName("roles");
    authorities.setAuthorityPrefix("ROLE_");
    var converter = new JwtAuthenticationConverter();
    converter.setJwtGrantedAuthoritiesConverter(authorities);
    return converter;
  }
}
