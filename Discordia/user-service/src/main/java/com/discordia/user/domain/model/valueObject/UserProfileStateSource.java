package com.discordia.user.domain.model.valueObject;

/**
 * Origen del estado del perfil. {@code INACTIVITY} lo usa el cliente para el ausente automático y
 * para volver a {@code ONLINE} cuando hay actividad; solo se conserva junto con {@code IDLE}.
 */
public enum UserProfileStateSource {
  MANUAL,
  INACTIVITY
}
