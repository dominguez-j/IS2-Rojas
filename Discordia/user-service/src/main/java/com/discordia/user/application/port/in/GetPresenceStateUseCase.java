package com.discordia.user.application.port.in;

import com.discordia.user.domain.model.valueObject.UserProfileState;
import java.util.Optional;

/**
 * Estado elegido del perfil de una cuenta activa. Messaging lo usa cuando todavía no recibió ningún
 * {@code users.presence.state-changed.v1} de ese usuario, para no asumirlo en línea.
 */
public interface GetPresenceStateUseCase {
  Optional<UserProfileState> execute(String username);
}
