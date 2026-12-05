package com.discordia.bis.application.port.out;

import com.discordia.bis.domain.model.valueObject.ObjectVersion;
import java.net.URI;

/**
 * Firma temporalmente una generación GCS mediante identidad administrada; no almacenar su
 * resultado.
 */
public interface ThumbnailSourceSigner {
  /**
   * @param source generación exacta aprobada @return URL GET efímera; error técnico si IAM no puede
   *     firmar; nunca registrar
   */
  URI sign(ObjectVersion source);
}
