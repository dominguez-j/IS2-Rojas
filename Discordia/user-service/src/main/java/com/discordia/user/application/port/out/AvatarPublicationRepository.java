package com.discordia.user.application.port.out;

import com.discordia.user.application.model.AvatarPublication;
import java.time.Duration;
import java.util.List;

/** Persistencia de reservas recuperables; no realiza llamadas al broker. */
public interface AvatarPublicationRepository {
  /**
   * Reclama mensajes pendientes o reservas vencidas, usando la hora de PostgreSQL.
   *
   * @param capacity cantidad máxima positiva, limitada por capacidad local
   * @param lease duración de la reserva
   * @return mensajes reclamados con token nuevo; vacío si no hay trabajo elegible
   */
  List<AvatarPublication> claim(int capacity, Duration lease);

  /**
   * Confirma publicación si el reclamo todavía pertenece al llamador.
   *
   * @param publication mensaje reclamado
   * @return false si el token o su plazo ya no son vigentes
   */
  boolean confirm(AvatarPublication publication);

  /**
   * Conserva el fallo y programa otra publicación con la misma identidad.
   *
   * @param publication mensaje reclamado
   * @param delay espera calculada por la política de aplicación
   * @return false si el reclamo ya quedó obsoleto
   */
  boolean fail(AvatarPublication publication, Duration delay);
}
