package com.discordia.bis.application.model.valueObject;

import com.discordia.bis.application.port.out.ContractVault;
import com.discordia.bis.domain.model.valueObject.UploadKind;
import java.util.Arrays;
import lombok.Getter;
import lombok.RequiredArgsConstructor;

/**
 * Contrato del resultado de una miniatura por tipo de carga: tipo de evento, exchange y routing
 * key. La generación es la misma para todos; cada consumidor recibe solo las de su tipo.
 */
@Getter
@RequiredArgsConstructor
public enum ThumbnailContract {
  /** Miniatura de un avatar, para el servicio de perfiles. */
  AVATAR(
      UploadKind.AVATAR,
      ContractVault.THUMBNAIL_COMPLETED_EVENT_TYPE,
      ContractVault.EVENTS_EXCHANGE,
      ContractVault.THUMBNAIL_COMPLETED_ROUTING_KEY),
  /** Miniatura del ícono de un servidor, para el servicio de servidores. */
  SERVER_ICON(
      UploadKind.SERVER_ICON,
      ContractVault.SERVER_ICON_THUMBNAIL_COMPLETED_EVENT_TYPE,
      ContractVault.SERVER_ICON_EVENTS_EXCHANGE,
      ContractVault.SERVER_ICON_THUMBNAIL_COMPLETED_ROUTING_KEY);

  private final UploadKind kind;
  private final String eventType;
  private final String exchange;
  private final String routingKey;

  /**
   * Contrato de un tipo con miniatura.
   *
   * @param kind tipo no nulo que genera miniatura
   * @return contrato del tipo; los tipos sin miniatura no tienen uno
   */
  public static ThumbnailContract of(UploadKind kind) {
    return Arrays.stream(values())
        .filter(contract -> contract.kind == kind)
        .findFirst()
        .orElseThrow();
  }
}
