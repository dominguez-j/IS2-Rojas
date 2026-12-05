package com.discordia.bis.application.model.valueObject;

import com.discordia.bis.application.port.out.ContractVault;
import com.discordia.bis.domain.model.valueObject.UploadKind;
import java.util.Arrays;
import java.util.Optional;
import lombok.Getter;
import lombok.RequiredArgsConstructor;

/**
 * Contrato del resultado de validación de cada tipo de carga: tipo de evento, exchange y routing
 * key. Cada consumidor recibe solo lo suyo; el servicio de perfiles no ve resultados de emojis.
 */
@Getter
@RequiredArgsConstructor
public enum ValidationContract {
  /** Resultado de un avatar, para el servicio de perfiles. */
  AVATAR(
      UploadKind.AVATAR,
      ContractVault.VALIDATION_COMPLETED_EVENT_TYPE,
      ContractVault.EVENTS_EXCHANGE,
      ContractVault.VALIDATION_COMPLETED_ROUTING_KEY),
  /** Resultado de un emoji personalizado, para el servicio de servidores. */
  EMOJI(
      UploadKind.EMOJI,
      ContractVault.EMOJI_VALIDATION_COMPLETED_EVENT_TYPE,
      ContractVault.EMOJI_EVENTS_EXCHANGE,
      ContractVault.EMOJI_VALIDATION_COMPLETED_ROUTING_KEY),
  /** Resultado del ícono de un servidor, para el servicio de servidores. */
  SERVER_ICON(
      UploadKind.SERVER_ICON,
      ContractVault.SERVER_ICON_VALIDATION_COMPLETED_EVENT_TYPE,
      ContractVault.SERVER_ICON_EVENTS_EXCHANGE,
      ContractVault.SERVER_ICON_VALIDATION_COMPLETED_ROUTING_KEY);

  private final UploadKind kind;
  private final String eventType;
  private final String exchange;
  private final String routingKey;

  /**
   * Contrato de un tipo de carga.
   *
   * @param kind tipo no nulo
   * @return contrato del tipo; todo tipo tiene uno
   */
  public static ValidationContract of(UploadKind kind) {
    return Arrays.stream(values())
        .filter(contract -> contract.kind == kind)
        .findFirst()
        .orElseThrow();
  }

  /**
   * Contrato que publica el tipo de evento indicado.
   *
   * @param eventType tipo de evento; nulo o desconocido no tiene contrato
   * @return contrato correspondiente, o vacío si el tipo no es un resultado de validación
   */
  public static Optional<ValidationContract> ofEventType(String eventType) {
    return Arrays.stream(values())
        .filter(contract -> contract.eventType.equals(eventType))
        .findFirst();
  }
}
