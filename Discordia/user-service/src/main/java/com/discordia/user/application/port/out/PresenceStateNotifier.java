package com.discordia.user.application.port.out;

import com.discordia.user.domain.model.valueObject.UserProfileState;
import com.discordia.user.domain.model.valueObject.Username;

/**
 * Avisa en tiempo real que cambió el estado elegido del perfil, después de que la transacción
 * actual confirme. Messaging lo combina con la conexión para calcular el estado visible.
 */
public interface PresenceStateNotifier {
  void notifyAfterCommit(Username owner, UserProfileState state);
}
