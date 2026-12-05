package com.discordia.user.configuration.avatar;

import com.discordia.user.adapter.out.persistence.repository.avatar.*;
import com.discordia.user.application.port.out.*;
import com.discordia.user.application.service.AvatarOutboxPublicationService;
import com.discordia.user.configuration.secrets.AvatarConfigVault;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/** Ensambla coordinación de base y publicación sin una transacción que abarque el broker. */
@Configuration
public class AvatarOutboxConfiguration {
  @Bean
  AvatarPublicationRepository avatarPublicationRepository(
      AvatarOutboxRepository repository, PlatformTransactionManager manager) {
    return new AvatarPublicationRepositoryAdapter(repository, new TransactionTemplate(manager));
  }

  @Bean
  AvatarOutboxPublicationService avatarOutboxPublicationService(
      AvatarPublicationRepository repository,
      AvatarMessagePublisher publisher,
      AvatarConfigVault config) {
    return new AvatarOutboxPublicationService(
        repository, publisher, config.outboxInitialBackoff(), config.outboxMaximumBackoff());
  }
}
