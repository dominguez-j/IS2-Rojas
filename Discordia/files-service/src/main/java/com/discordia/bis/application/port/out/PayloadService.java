package com.discordia.bis.application.port.out;

import com.discordia.bis.application.model.valueObject.ObjectLocation;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Codificación de datos internos de coordinación; no define mensajes públicos ni realiza I/O. */
public interface PayloadService {
  /**
   * @param field nombre no vacío del campo
   * @param id identificador no nulo
   * @return objeto JSON con ese identificador, sin persistirlo
   */
  String buildPayloadFromUuid(String field, UUID id);

  /**
   * @param payload objeto JSON válido
   * @param field campo obligatorio que contiene un UUID textual válido
   * @return identificador extraído, sin modificar el payload
   * @throws com.discordia.bis.application.exception.MessageConflict si falta el campo o no es texto
   */
  UUID getUuidFromPayload(String payload, String field);

  /**
   * @param payload array JSON de ubicaciones internas con bucket y object válidos
   * @return lista mutable de ubicaciones; vacía para un array vacío
   */
  List<ObjectLocation> getLocationFromPayload(String payload);

  /**
   * @param map campos internos serializables no nulos
   * @return objeto JSON, sin acceso a almacenamiento
   */
  String buildPayloadFromMap(Map<?, ?> map);

  /**
   * @param locations ubicaciones internas no nulas de una carga
   * @return array JSON con esas ubicaciones, sin persistirlo
   */
  String buildPayloadFromLocations(
      java.util.Collection<com.discordia.bis.application.model.valueObject.ObjectLocation>
          locations);
}
