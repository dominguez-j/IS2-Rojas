package com.discordia.bis.application.model.factory.promotion;

import com.discordia.bis.application.command.validation.beginPromotion.BeginPromotion;
import com.discordia.bis.application.model.valueObject.Promotion;
import java.time.Instant;

/** Construye el intento durable que se registra antes de copiar en GCS. */
public interface PromotionFactory {
  /**
   * @param input carga y destino autorizados
   * @param now reloj durable
   * @return promoción UNCERTAIN nueva, sin efectuar la copia
   */
  Promotion create(BeginPromotion input, Instant now);
}
