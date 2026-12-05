package com.discordia.user.application.port.out;

/**
 * Indica si la funcionalidad de miniaturas está habilitada por configuración.
 *
 * <p>Cuando está deshabilitada no se consumen eventos de miniatura ni se firman miniaturas
 * existentes. El avatar original y su color de fallback no cambian.
 */
@FunctionalInterface
public interface AvatarThumbnailFeature {
  /** Funcionalidad habilitada; útil para pruebas y configuración explícita. */
  AvatarThumbnailFeature ENABLED = () -> true;

  /** Funcionalidad deshabilitada, que es el valor predeterminado. */
  AvatarThumbnailFeature DISABLED = () -> false;

  /**
   * @return {@code true} solo cuando el operador habilitó explícitamente la funcionalidad
   */
  boolean enabled();
}
