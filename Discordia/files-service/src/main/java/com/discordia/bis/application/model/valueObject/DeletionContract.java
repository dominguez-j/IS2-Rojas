package com.discordia.bis.application.model.valueObject;

import com.discordia.bis.application.port.out.ContractVault;
import com.discordia.bis.domain.model.valueObject.UploadKind;
import java.util.Arrays;
import lombok.Getter;
import lombok.RequiredArgsConstructor;

/**
 * Contrato de baja de cada tipo de carga: de qué cola y con qué tipo de evento llega la solicitud,
 * y con qué tipo, exchange y routing key se confirma. Cada emisor recibe solo sus confirmaciones:
 * el servicio de perfiles no ve bajas de emojis ni el de servidores bajas de avatares.
 */
@Getter
@RequiredArgsConstructor
public enum DeletionContract {
  /** Baja de un avatar, pedida por el servicio de perfiles. */
  AVATAR(
      UploadKind.AVATAR,
      ContractVault.DELETION_REQUESTED_EVENT_TYPE,
      ContractVault.COMMANDS_EXCHANGE,
      ContractVault.DELETION_REQUESTED_ROUTING_KEY,
      ContractVault.DELETION_QUEUE,
      ContractVault.DEAD_LETTER_EXCHANGE,
      ContractVault.DELETION_DEAD_LETTER_QUEUE,
      ContractVault.DELETION_DEAD_LETTER_ROUTING_KEY,
      ContractVault.DELETION_COMPLETED_EVENT_TYPE,
      ContractVault.EVENTS_EXCHANGE,
      ContractVault.DELETION_COMPLETED_ROUTING_KEY),
  /** Baja de un emoji personalizado, pedida por el servicio de servidores. */
  EMOJI(
      UploadKind.EMOJI,
      ContractVault.EMOJI_DELETION_REQUESTED_EVENT_TYPE,
      ContractVault.EMOJI_COMMANDS_EXCHANGE,
      ContractVault.EMOJI_DELETION_REQUESTED_ROUTING_KEY,
      ContractVault.EMOJI_DELETION_QUEUE,
      ContractVault.EMOJI_DEAD_LETTER_EXCHANGE,
      ContractVault.EMOJI_DELETION_DEAD_LETTER_QUEUE,
      ContractVault.EMOJI_DELETION_DEAD_LETTER_ROUTING_KEY,
      ContractVault.EMOJI_DELETION_COMPLETED_EVENT_TYPE,
      ContractVault.EMOJI_EVENTS_EXCHANGE,
      ContractVault.EMOJI_DELETION_COMPLETED_ROUTING_KEY),
  /** Baja del ícono de un servidor, pedida por el servicio de servidores. */
  SERVER_ICON(
      UploadKind.SERVER_ICON,
      ContractVault.SERVER_ICON_DELETION_REQUESTED_EVENT_TYPE,
      ContractVault.SERVER_ICON_COMMANDS_EXCHANGE,
      ContractVault.SERVER_ICON_DELETION_REQUESTED_ROUTING_KEY,
      ContractVault.SERVER_ICON_DELETION_QUEUE,
      ContractVault.SERVER_ICON_DEAD_LETTER_EXCHANGE,
      ContractVault.SERVER_ICON_DELETION_DEAD_LETTER_QUEUE,
      ContractVault.SERVER_ICON_DELETION_DEAD_LETTER_ROUTING_KEY,
      ContractVault.SERVER_ICON_DELETION_COMPLETED_EVENT_TYPE,
      ContractVault.SERVER_ICON_EVENTS_EXCHANGE,
      ContractVault.SERVER_ICON_DELETION_COMPLETED_ROUTING_KEY);

  private final UploadKind kind;
  private final String requestedEventType;
  private final String commandsExchange;
  private final String requestedRoutingKey;
  private final String queue;
  private final String deadLetterExchange;
  private final String deadLetterQueue;
  private final String deadLetterRoutingKey;
  private final String completedEventType;
  private final String eventsExchange;
  private final String completedRoutingKey;

  /**
   * Contrato de baja de un tipo de carga.
   *
   * @param kind tipo no nulo
   * @return contrato del tipo; todo tipo tiene uno
   */
  public static DeletionContract of(UploadKind kind) {
    return Arrays.stream(values())
        .filter(contract -> contract.kind == kind)
        .findFirst()
        .orElseThrow();
  }
}
