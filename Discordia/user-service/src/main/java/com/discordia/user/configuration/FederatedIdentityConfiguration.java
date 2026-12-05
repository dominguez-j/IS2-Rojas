package com.discordia.user.configuration;

import com.discordia.user.adapter.out.integration.GoogleFederatedIdentityProvider;
import com.discordia.user.adapter.out.integration.GoogleIdTokenValidator;
import com.discordia.user.application.command.createprofile.CreateUserProfileCommandHandler;
import com.discordia.user.application.port.in.FederatedLoginUseCase;
import com.discordia.user.application.port.out.FederatedIdentityProviderPort;
import com.discordia.user.application.port.out.FederatedIdentityRepositoryPort;
import com.discordia.user.application.port.out.UserRepositoryPort;
import com.discordia.user.application.usecase.FederatedLoginService;
import java.util.Arrays;
import java.util.List;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;

@Configuration
public class FederatedIdentityConfiguration {

  @Bean
  FederatedLoginUseCase federatedLoginUseCase(
      FederatedIdentityProviderPort providerPort,
      FederatedIdentityRepositoryPort identityRepository,
      UserRepositoryPort userRepository,
      CreateUserProfileCommandHandler createProfile) {
    FederatedLoginService service =
        new FederatedLoginService(providerPort, identityRepository, userRepository, createProfile);
    return new TransactionalFederatedLoginUseCase(service);
  }

  @Bean
  FederatedIdentityProviderPort googleFederatedIdentityProvider(
      @Value("${federated.google.jwk-set-uri:https://www.googleapis.com/oauth2/v3/certs}")
          String jwkSetUri,
      @Value("${federated.google.allowed-client-ids:}") String allowedClientIds) {
    var decoder = NimbusJwtDecoder.withJwkSetUri(jwkSetUri).build();
    decoder.setJwtValidator(new GoogleIdTokenValidator(parseClientIds(allowedClientIds)));
    return new GoogleFederatedIdentityProvider(decoder);
  }

  private List<String> parseClientIds(String allowedClientIds) {
    return Arrays.stream(allowedClientIds.split(","))
        .map(String::strip)
        .filter(value -> !value.isEmpty())
        .toList();
  }
}
