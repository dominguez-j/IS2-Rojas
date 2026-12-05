package com.discordia.bis.adapter.out.messaging;

import com.discordia.bis.application.model.valueObject.ValidationEvent;
import java.util.Optional;
import org.mapstruct.Mapper;
import org.mapstruct.ReportingPolicy;

/**
 * MapStruct convierte eventos al DTO del contrato; la ausencia Optional se convierte a null solo en
 * esta frontera.
 */
@Mapper(componentModel = "spring", unmappedTargetPolicy = ReportingPolicy.ERROR)
public interface ValidationMessageMapper {
  /**
   * Mapea campos sin cambiar identidad ni publicar. MapStruct devuelve null para entrada null.
   *
   * @param event evento de aplicación o null
   * @return DTO de transporte o null si event es null
   */
  ValidationMessage toMessage(ValidationEvent event);

  /**
   * Convierte Optional no nulo al texto o null permitido por transporte.
   *
   * @param value Optional no nulo; su ausencia se traduce a null de transporte
   * @return texto presente o null
   */
  default String stringValue(Optional<String> value) {
    return value.orElse(null);
  }

  /**
   * Convierte Optional no nulo al número o null permitido por transporte.
   *
   * @param value Optional no nulo; su ausencia se traduce a null de transporte
   * @return generación presente o null
   */
  default Long generationValue(Optional<Long> value) {
    return value.orElse(null);
  }
}
