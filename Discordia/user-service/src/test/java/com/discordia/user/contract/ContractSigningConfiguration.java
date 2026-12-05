package com.discordia.user.contract;

import com.discordia.user.application.port.out.SignedUrlProvider;
import com.discordia.user.configuration.secrets.AvatarConfigVault;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.context.annotation.Profile;

@TestConfiguration(proxyBeanMethods = false)
@Profile("contract")
public class ContractSigningConfiguration {
  @Bean
  @Primary
  SignedUrlProvider contractSignedUrlProvider(AvatarConfigVault secrets) {
    return new ContractSignedUrlProvider(secrets);
  }
}
