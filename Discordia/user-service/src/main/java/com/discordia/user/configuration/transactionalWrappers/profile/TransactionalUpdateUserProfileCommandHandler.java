package com.discordia.user.configuration.transactionalWrappers.profile;

import com.discordia.user.application.command.updateprofile.*;
import com.discordia.user.application.result.UserProfileDetails;
import lombok.RequiredArgsConstructor;
import org.springframework.transaction.annotation.Transactional;

/** Ejecuta la lectura, edición y guardado del perfil en una única transacción de base. */
@RequiredArgsConstructor
public class TransactionalUpdateUserProfileCommandHandler
    implements UpdateUserProfileCommandHandler {
  private final UpdateUserProfileCommandHandler profileUpdateHandler;

  @Override
  @Transactional
  public UserProfileDetails handle(UpdateUserProfileCommand updateProfileCommand) {
    return profileUpdateHandler.handle(updateProfileCommand);
  }
}
