package com.discordia.bis.adapter.in.messaging;

import com.discordia.bis.application.exception.InvalidDeletionRequest;
import com.discordia.bis.application.model.valueObject.DeletionContract;
import com.discordia.bis.application.model.valueObject.DeletionRequest;
import java.time.Instant;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;
import tools.jackson.core.StreamReadFeature;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Traduce solicitudes de baja del contrato de la cola que las entregó (avatar v3 o emoji v1): la
 * ubicación física se resuelve dentro de BIS y el tipo de carga lo fija el contrato.
 */
@RequiredArgsConstructor
@Component
@ConditionalOnProperty(name = "bis.deletion.enabled", havingValue = "true")
public final class DeletionMessageDecoder {
  private final JsonMapper json;

  @Autowired
  public DeletionMessageDecoder() {
    this(JsonMapper.builder().enable(StreamReadFeature.STRICT_DUPLICATE_DETECTION).build());
  }

  public DeletionRequest decode(byte[] body, DeletionContract contract) {
    if (body == null || body.length > 65536) throw new InvalidDeletionRequest();
    try {
      JsonNode message = json.readTree(body);
      if (!message.isObject()
          || message.size() != 7
          || !contract.getRequestedEventType().equals(text(message, "event_type"))
          || !message.has("request_no")
          || !message.get("request_no").isIntegralNumber()
          || !message.get("request_no").canConvertToLong()) throw new InvalidDeletionRequest();
      String time = text(message, "not_before");
      if (!time.endsWith("Z")) throw new InvalidDeletionRequest();
      return new DeletionRequest(
          id(message, "event_id"),
          id(message, "deletion_id"),
          message.get("request_no").asLong(),
          id(message, "upload_id"),
          text(message, "reason"),
          Instant.parse(time),
          contract.getKind());
    } catch (RuntimeException failure) {
      throw new InvalidDeletionRequest();
    }
  }

  private static UUID id(JsonNode node, String key) {
    String value = text(node, key);
    UUID id = UUID.fromString(value);
    if (!id.toString().equalsIgnoreCase(value)) throw new InvalidDeletionRequest();
    return id;
  }

  private static String text(JsonNode node, String key) {
    if (node == null || !node.isObject() || !node.has(key) || !node.get(key).isString())
      throw new InvalidDeletionRequest();
    return node.get(key).asString();
  }
}
