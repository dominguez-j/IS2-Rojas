package com.discordia.user.configuration.avatar;

import com.discordia.user.application.command.confirmavatardeletion.*;
import com.discordia.user.application.command.deleteavatar.*;
import com.discordia.user.application.command.expireavatarupload.*;
import com.discordia.user.application.command.processavatarvalidation.*;
import com.discordia.user.application.command.registeravatarupload.*;
import com.discordia.user.application.command.retryavatardeletion.*;
import com.discordia.user.application.command.updateavatarcolor.*;
import com.discordia.user.application.port.in.AvatarMaintenanceUseCase;
import com.discordia.user.application.port.out.*;
import com.discordia.user.application.query.getavatar.*;
import com.discordia.user.application.service.AvatarCleanupService;
import com.discordia.user.application.service.AvatarProfileAccess;
import com.discordia.user.application.service.avatar.AvatarThumbnailInvalidator;
import com.discordia.user.application.service.avatar.AvatarThumbnailRefresh;
import com.discordia.user.application.usecase.avatar.AvatarMaintenanceService;
import com.discordia.user.configuration.secrets.AvatarConfigVault;
import com.discordia.user.configuration.transactionalWrappers.avatar.*;
import com.discordia.user.domain.model.valueObject.AvatarColor;
import com.discordia.user.domain.modelService.avatar.*;
import com.discordia.user.domain.policy.AvatarUploadPolicy;
import com.discordia.user.domain.port.out.AvatarDeletionInboxPort;
import com.discordia.user.domain.port.out.AvatarDeletionRepositoryPort;
import com.discordia.user.domain.port.out.AvatarSettingsRepositoryPort;
import com.discordia.user.domain.port.out.AvatarUploadRepositoryPort;
import com.discordia.user.domain.port.out.AvatarValidationInboxPort;
import com.discordia.user.domain.port.out.UserProfileRepositoryPort;
import java.time.Clock;
import org.springframework.context.annotation.*;

@Configuration
public class AvatarWorkflowConfiguration {
  @Bean
  AvatarSelectionService avatarSelection() {
    return new AvatarSelectionServiceImpl();
  }

  @Bean
  AvatarCleanupPort avatarCleanup(
      AvatarDeletionRepositoryPort avatarDeletionRepository,
      AvatarDeletionDispatchPort avatarDeletionOutboxPort,
      Clock applicationClock,
      AvatarConfigVault avatarConfiguration) {
    return new AvatarCleanupService(
        avatarDeletionRepository,
        avatarDeletionOutboxPort,
        applicationClock,
        avatarConfiguration.deletionRetryInterval(),
        avatarConfiguration.deletionSafetySeconds());
  }

  @Bean
  AvatarMaintenanceUseCase avatarMaintenance(
      AvatarUploadRepositoryPort avatarUploadRepository,
      AvatarDeletionRepositoryPort avatarDeletionRepository,
      ExpireAvatarUploadCommandHandler expireAvatarUploadCommandHandler,
      RetryAvatarDeletionCommandHandler retryAvatarDeletionCommandHandler,
      Clock applicationClock) {
    return new AvatarMaintenanceService(
        avatarUploadRepository,
        avatarDeletionRepository,
        expireAvatarUploadCommandHandler,
        retryAvatarDeletionCommandHandler,
        applicationClock);
  }

  @Bean
  RetryAvatarDeletionCommandHandler retryAvatarDeletion(
      AvatarDeletionRepositoryPort deletions,
      AvatarDeletionDispatchPort dispatch,
      Clock clock,
      AvatarConfigVault secrets) {
    return new TransactionalRetryAvatarDeletionCommandHandler(
        new RetryAvatarDeletionCommandHandlerImpl(
            deletions, dispatch, clock, secrets.deletionRetryInterval()));
  }

  @Bean
  ConfirmAvatarDeletionCommandHandler confirmAvatarDeletion(
      AvatarDeletionRepositoryPort deletions,
      AvatarDeletionInboxPort inbox,
      Clock clock,
      AvatarDeletionDispatchPort dispatch) {
    return new TransactionalConfirmAvatarDeletionCommandHandler(
        new ConfirmAvatarDeletionCommandHandlerImpl(deletions, inbox, clock, dispatch));
  }

  @Bean
  AvatarUploadPolicy avatarUploadPolicy(AvatarConfigVault secrets) {
    return new AvatarUploadPolicy(secrets.confirmationGrace());
  }

  @Bean
  AvatarColor defaultAvatarColor(AvatarConfigVault secrets) {
    return new AvatarColor(secrets.defaultFallbackColor());
  }

  @Bean
  AvatarThumbnailFeature avatarThumbnailFeature(AvatarConfigVault secrets) {
    return secrets::thumbnailEnabled;
  }

  @Bean
  RegisterAvatarUploadCommandHandler registerAvatarUpload(
      AvatarUploadRepositoryPort uploads,
      UserProfileRepositoryPort profiles,
      AvatarUploadPolicy policy,
      Clock clock) {
    return new TransactionalRegisterAvatarUploadCommandHandler(
        new RegisterAvatarUploadCommandHandlerImpl(uploads, profiles, policy, clock));
  }

  @Bean
  ProcessAvatarValidationCommandHandler processAvatarValidation(
      AvatarUploadRepositoryPort uploads,
      AvatarValidationInboxPort inbox,
      AvatarSettingsRepositoryPort settings,
      AvatarCleanupPort cleanup,
      Clock clock,
      AvatarSelectionService selection,
      AvatarThumbnailInvalidator thumbnails,
      AvatarThumbnailRefresh thumbnailRefresh) {
    return new TransactionalProcessAvatarValidationCommandHandler(
        new ProcessAvatarValidationCommandHandlerImpl(
            uploads, inbox, settings, cleanup, clock, selection, thumbnails, thumbnailRefresh));
  }

  @Bean
  ExpireAvatarUploadCommandHandler expireAvatarUpload(
      AvatarUploadRepositoryPort uploads,
      Clock clock,
      AvatarCleanupPort cleanup,
      AvatarThumbnailInvalidator thumbnails) {
    return new TransactionalExpireAvatarUploadCommandHandler(
        new ExpireAvatarUploadCommandHandlerImpl(uploads, clock, cleanup, thumbnails));
  }

  @Bean
  GetAvatarQueryHandler getAvatar(
      AvatarProfileAccess access,
      AvatarUploadRepositoryPort uploads,
      AvatarSettingsRepositoryPort settings,
      SignedUrlProvider signer,
      AvatarConfigVault secrets) {
    return new GetAvatarQueryHandlerImpl(
        access, uploads, settings, signer, new AvatarColor(secrets.defaultFallbackColor()));
  }

  @Bean
  DeleteAvatarCommandHandler deleteAvatar(
      AvatarProfileAccess access,
      AvatarUploadRepositoryPort uploads,
      AvatarSettingsRepositoryPort settings,
      AvatarCleanupPort cleanup,
      Clock clock,
      AvatarThumbnailInvalidator thumbnails) {
    return new TransactionalDeleteAvatarCommandHandler(
        new DeleteAvatarCommandHandlerImpl(access, uploads, settings, cleanup, thumbnails, clock));
  }

  @Bean
  UpdateAvatarColorCommandHandler updateAvatarColor(
      AvatarProfileAccess access,
      AvatarUploadRepositoryPort uploads,
      AvatarSettingsRepositoryPort settings) {
    return new TransactionalUpdateAvatarColorCommandHandler(
        new UpdateAvatarColorCommandHandlerImpl(access, uploads, settings));
  }
}
