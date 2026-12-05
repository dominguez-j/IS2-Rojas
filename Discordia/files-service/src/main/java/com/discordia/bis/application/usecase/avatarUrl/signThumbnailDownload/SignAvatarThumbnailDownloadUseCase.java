package com.discordia.bis.application.usecase.avatarUrl.signThumbnailDownload;

import com.discordia.bis.application.policy.AvatarUrlPolicy;
import com.discordia.bis.application.port.out.AvatarDownloadSigner;
import com.discordia.bis.application.result.AvatarDownloadGrant;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
@ConditionalOnProperty(name = "bis.avatar-url.enabled", havingValue = "true")
public class SignAvatarThumbnailDownloadUseCase {
  private final AvatarDownloadSigner signer;

  /**
   * Firma la generación exacta de una miniatura disponible.
   *
   * @param object clave thumbnails/&lt;upload_id&gt;.webp
   * @param generation generación decimal positiva
   * @return URL GET y vencimiento
   * @throws com.discordia.bis.application.exception.InvalidAvatarUrlRequest si la referencia es
   *     ajena
   * @throws com.discordia.bis.application.exception.AvatarSigningFailure si GCS no puede firmar
   */
  public AvatarDownloadGrant handle(String object, String generation) {
    return signer.sign(object, AvatarUrlPolicy.requireThumbnail(object, generation));
  }
}
