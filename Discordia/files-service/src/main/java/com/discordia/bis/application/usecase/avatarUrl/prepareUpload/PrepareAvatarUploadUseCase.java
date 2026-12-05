package com.discordia.bis.application.usecase.avatarUrl.prepareUpload;

import com.discordia.bis.application.port.out.AvatarUploadSigner;
import com.discordia.bis.application.result.AvatarUploadGrant;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
@ConditionalOnProperty(name = "bis.avatar-url.enabled", havingValue = "true")
public class PrepareAvatarUploadUseCase {
  private final ReserveAvatarUploadUseCase reserve;
  private final AvatarUploadSigner signer;

  /**
   * Reserva y firma la carga de un avatar.
   *
   * @param owner username canónico del propietario
   * @param idempotencyKey clave estable para reintentos
   * @param contentType MIME declarado
   * @return permiso PUT con el identificador y la referencia pendiente
   * @throws com.discordia.bis.application.exception.ExpiredAvatarReservation si la reserva venció
   * @throws com.discordia.bis.application.exception.AvatarSigningFailure si GCS no puede firmar
   */
  public AvatarUploadGrant prepare(String owner, UUID idempotencyKey, String contentType) {
    return signer.sign(reserve.reserve(owner, idempotencyKey, contentType));
  }
}
