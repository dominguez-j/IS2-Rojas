package com.discordia.bis.application.usecase.avatarUrl.signAvatarDownload;

import com.discordia.bis.application.policy.AvatarUrlPolicy;
import com.discordia.bis.application.port.out.AvatarDownloadSigner;
import com.discordia.bis.application.result.AvatarDownloadGrant;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
@ConditionalOnProperty(name = "bis.avatar-url.enabled", havingValue = "true")
public class SignAvatarDownloadUseCase {
  private final AvatarDownloadSigner signer;

  /**
   * Firma la generación exacta de un original aprobado.
   *
   * @param object clave avatars/&lt;upload_id&gt;
   * @param generation generación decimal positiva
   * @return URL GET y vencimiento
   * @throws com.discordia.bis.application.exception.InvalidAvatarUrlRequest si la referencia es
   *     ajena
   * @throws com.discordia.bis.application.exception.AvatarSigningFailure si GCS no puede firmar
   */
  public AvatarDownloadGrant handle(String object, String generation) {
    return signer.sign(object, AvatarUrlPolicy.requireOriginal(object, generation));
  }
}
