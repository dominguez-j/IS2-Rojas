package com.discordia.server.application.usecase.emoji;

import java.util.UUID;
import org.springframework.stereotype.Component;

/**
 * Cantidad de emojis personalizados vigentes que admite un servidor: una base fija más los lugares
 * que suma el nivel de boosts (el Nivel 1 agrega {@link #LEVEL_ONE_BONUS_SLOTS}).
 */
@Component
public class ServerEmojiCapacity {

  public static final int BASE_SLOTS = 50;
  public static final int LEVEL_ONE_BONUS_SLOTS = 20;

  public int of(UUID serverId) {
    return BASE_SLOTS + boostBonusSlots(serverId);
  }

  // TODO: devolver LEVEL_ONE_BONUS_SLOTS cuando el servidor tenga 5 o más boosts acumulados.
  // Depende de la historia "Usar puntos para boostear un servidor", que todavía no existe; hoy
  // ningún servidor tiene boosts, así que no suma lugares.
  private int boostBonusSlots(UUID serverId) {
    return 0;
  }
}
