package com.discordia.bis.adapter.out.image.model;

import com.discordia.bis.adapter.exception.IncompleteImageInspection;
import com.discordia.bis.application.model.valueObject.SourceImage;
import com.discordia.bis.domain.exception.ImageInspectionRejected;
import com.discordia.bis.domain.policy.Validator;
import com.discordia.bis.domain.policy.image.ImageFormatPolicy;
import java.nio.ByteBuffer;
import java.util.Objects;
import java.util.Optional;
import lombok.Getter;
import lombok.experimental.Accessors;

/**
 * Contexto local de una inspección. Conserva bytes compartidos de solo lectura y hechos
 * descubiertos; no retiene readers, streams ni píxeles. No se comparte entre ejecuciones.
 */
public final class ImageInspection {
  @Getter
  @Accessors(fluent = true)
  private final SourceImage source;

  private final ByteBuffer bytes;
  private Optional<ImageFormatPolicy> selectedPolicy = Optional.empty();
  private Optional<ImageHeader> discoveredHeader = Optional.empty();

  public ImageInspection(SourceImage source) {
    this.source = Objects.requireNonNull(source);
    bytes = source.bytes();
  }

  /** Devuelve una vista independiente para que cada regla conserve su propio cursor. */
  public ByteBuffer bytes() {
    return bytes.asReadOnlyBuffer();
  }

  /**
   * Ejecuta un paso y devuelve esta misma instancia; los fallos cortan la cadena.
   *
   * @param validator paso no nulo; sus hechos requeridos deben estar disponibles
   * @return este contexto, con los hechos que haya incorporado el paso
   * @throws ImageInspectionRejected ante rechazo de contenido
   * @throws RuntimeException ante una falla técnica o composición incorrecta
   */
  public ImageInspection apply(Validator<ImageInspection> validator) {
    Objects.requireNonNull(validator).validate(this);
    return this;
  }

  public void recordPolicy(ImageFormatPolicy policy) {
    if (selectedPolicy.isPresent()) throw new IncompleteImageInspection();
    selectedPolicy = Optional.of(Objects.requireNonNull(policy));
  }

  public ImageFormatPolicy policy() {
    return selectedPolicy.orElseThrow(IncompleteImageInspection::new);
  }

  public void recordHeader(ImageHeader header) {
    if (discoveredHeader.isPresent()) throw new IncompleteImageInspection();
    discoveredHeader = Optional.of(Objects.requireNonNull(header));
  }

  public ImageHeader header() {
    return discoveredHeader.orElseThrow(IncompleteImageInspection::new);
  }
}
