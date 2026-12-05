package com.discordia.bis.security;

import com.discordia.bis.application.exception.InvalidServiceIdentity;
import com.discordia.bis.application.port.out.ConfigVault;
import com.discordia.bis.application.port.out.ServiceIdentityVerifier;
import com.discordia.bis.configuration.exception.InvalidWorkerConfiguration;
import java.util.List;
import java.util.Map;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.annotation.Order;
import org.springframework.security.authorization.AuthorizationDecision;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.core.Authentication;
import org.springframework.security.oauth2.core.DefaultOAuth2AuthenticatedPrincipal;
import org.springframework.security.oauth2.core.OAuth2AuthenticatedPrincipal;
import org.springframework.security.oauth2.server.resource.authentication.BearerTokenAuthentication;
import org.springframework.security.oauth2.server.resource.introspection.BadOpaqueTokenException;
import org.springframework.security.web.SecurityFilterChain;

@Configuration(proxyBeanMethods = false)
@ConditionalOnProperty(name = "bis.message-upload.enabled", havingValue = "true")
class MessageUploadSecurityConfiguration {
  @Bean
  @Order(1)
  SecurityFilterChain messageUploadSecurity(
      HttpSecurity http, ConfigVault config, ServiceIdentityVerifier verifier) {
    if (config.messageUploadAudience().isBlank() || config.messageUploadCaller().isBlank()) {
      throw new InvalidWorkerConfiguration();
    }
    return http.securityMatcher(
            "/internal/v1/message-uploads",
            "/internal/v1/message-uploads/{uploadId}",
            "/api/v1/attachments/{uploadId}/download")
        .csrf(AbstractHttpConfigurer::disable)
        .sessionManagement(
            session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
        .authorizeHttpRequests(
            requests ->
                requests
                    .requestMatchers("/api/v1/attachments/{uploadId}/download")
                    .access(
                        (authentication, context) ->
                            new AuthorizationDecision(
                                hasSubject(
                                    authentication.get(), config.messageDownloadGatewaySubject())))
                    .anyRequest()
                    .access(
                        (authentication, context) ->
                            new AuthorizationDecision(
                                hasSubject(authentication.get(), config.messageUploadCaller()))))
        .oauth2ResourceServer(
            oauth ->
                oauth.opaqueToken(
                    settings -> settings.introspector(token -> authenticate(verifier, token))))
        .build();
  }

  private static OAuth2AuthenticatedPrincipal authenticate(
      ServiceIdentityVerifier verifier, String token) {
    try {
      var subject = verifier.verifySubject(token);
      return new DefaultOAuth2AuthenticatedPrincipal(subject, Map.of("sub", subject), List.of());
    } catch (InvalidServiceIdentity failure) {
      throw new BadOpaqueTokenException(failure.getMessage());
    }
  }

  private static boolean hasSubject(Authentication authentication, String subject) {
    return authentication instanceof BearerTokenAuthentication token
        && token.isAuthenticated()
        && !subject.isBlank()
        && subject.equals(token.getName());
  }
}
