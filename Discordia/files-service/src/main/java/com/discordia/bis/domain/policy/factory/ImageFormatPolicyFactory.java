package com.discordia.bis.domain.policy.factory;

import com.discordia.bis.domain.policy.image.ImageFormatPolicy;
import java.nio.ByteBuffer;
import java.util.Optional;

/**
 * Selecciona entre políticas registradas usando la firma; no valida el archivo completo ni muta su
 * buffer.
 */
public interface ImageFormatPolicyFactory {
  /**
   * Busca la primera política compatible con los bytes restantes. El invocador todavía debe
   * ejecutar isValid.
   *
   * @param bytes buffer no nulo; archivo entre posición y límite
   * @return política compatible o vacío si no reconoce la firma
   */
  Optional<ImageFormatPolicy> create(ByteBuffer bytes);
}
