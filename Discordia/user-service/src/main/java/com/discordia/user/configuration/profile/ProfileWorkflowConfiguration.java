package com.discordia.user.configuration.profile;

import com.discordia.user.application.command.updateprofile.*;
import com.discordia.user.application.port.out.UserRepositoryPort;
import com.discordia.user.application.query.getprofile.GetUserProfileMapper;
import com.discordia.user.configuration.transactionalWrappers.profile.TransactionalUpdateUserProfileCommandHandler;
import com.discordia.user.domain.modelService.profile.*;
import com.discordia.user.domain.port.out.UserProfileRepositoryPort;
import java.time.Clock;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** Conecta las operaciones de perfil; conserva la transacción existente del alta de cuenta. */
@Configuration
public class ProfileWorkflowConfiguration {
  @Bean
  ProfileVisibilityService profileVisibility() {
    return new ProfileVisibilityServiceImpl();
  }

  @Bean
  UpdateUserProfileCommandHandler updateUserProfile(
      UserProfileRepositoryPort userProfileRepository,
      UserRepositoryPort userAccountRepository,
      UpdateUserProfileMapper profileChangesMapper,
      GetUserProfileMapper profileDetailsMapper,
      Clock applicationClock,
      com.discordia.user.domain.port.out.AvatarUploadRepositoryPort uploads,
      com.discordia.user.application.port.out.PresenceStateNotifier presenceNotifier) {
    return new TransactionalUpdateUserProfileCommandHandler(
        new UpdateUserProfileCommandHandlerImpl(
            userProfileRepository,
            userAccountRepository,
            profileChangesMapper,
            profileDetailsMapper,
            applicationClock,
            uploads,
            presenceNotifier));
  }
}
