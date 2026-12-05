package com.discordia.bis.adapter.in.messaging;

import com.discordia.bis.adapter.exception.MalformedGcsEvent;
import com.discordia.bis.application.port.out.ContractVault;
import com.discordia.bis.domain.model.valueObject.ObjectVersion;
import com.google.pubsub.v1.PubsubMessage;
import java.time.Instant;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

record GcsFinalizeMetadata(ObjectVersion object, Instant createdAt, JsonNode json) {
  static GcsFinalizeMetadata decode(JsonMapper mapper, PubsubMessage message, String bucket) {
    var attributes = message.getAttributesMap();
    if (!ContractVault.GCS_NOTIFICATION_PAYLOAD_FORMAT.equals(attributes.get("payloadFormat"))
        || message.getData().size() > 65536
        || message.getMessageId().isBlank()
        || message.getMessageId().length() > 200) {
      throw new MalformedGcsEvent();
    }
    try {
      var metadata = mapper.readTree(message.getData().toByteArray());
      var object = text(metadata, "name");
      var generation = text(metadata, "generation");
      if (!bucket.equals(text(metadata, "bucket"))
          || !object.equals(attributes.get("objectId"))
          || !generation.equals(attributes.get("objectGeneration"))
          || !generation.matches("[1-9][0-9]{0,18}")) {
        throw new MalformedGcsEvent();
      }
      return new GcsFinalizeMetadata(
          new ObjectVersion(bucket, object, Long.parseLong(generation)),
          Instant.parse(text(metadata, "timeCreated")),
          metadata);
    } catch (RuntimeException failure) {
      throw new MalformedGcsEvent(failure);
    }
  }

  long sizeBytes() {
    var size = text(json, "size");
    if (!size.matches("[1-9][0-9]{0,7}")) throw new MalformedGcsEvent();
    return Long.parseLong(size);
  }

  private static String text(JsonNode node, String field) {
    if (node == null || !node.isObject() || !node.has(field) || !node.get(field).isString()) {
      throw new MalformedGcsEvent();
    }
    return node.get(field).asString();
  }
}
