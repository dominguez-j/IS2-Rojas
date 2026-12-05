package com.discordia.bis.adapter.shared;

import com.discordia.bis.application.exception.MessageConflict;
import com.discordia.bis.application.model.valueObject.ObjectLocation;
import com.discordia.bis.application.port.out.PayloadService;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Consumer;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

@RequiredArgsConstructor
@Component
@ConditionalOnProperty(name = "bis.tasks.enabled", havingValue = "true")
public class JsonUtilities implements PayloadService {
  private final JsonMapper jsonMapper;

  @Override
  public String buildPayloadFromLocations(java.util.Collection<ObjectLocation> locations) {
    return this.jsonMapper.writeValueAsString(locations);
  }

  public boolean match(String first, String second) {
    return this.jsonMapper.readTree(first).equals(this.jsonMapper.readTree(second));
  }

  public void forEach(String json, Consumer<JsonNode> consumer) {
    this.jsonMapper.readTree(json).forEach(consumer);
  }

  @Override
  public String buildPayloadFromUuid(String field, UUID id) {
    return this.jsonMapper.writeValueAsString(Map.of(field, id.toString()));
  }

  public String buildPayloadFromMap(Map<?, ?> map) {
    return this.jsonMapper.writeValueAsString(map);
  }

  public UUID getUuidFromPayload(String payload, String field) {
    var value = this.jsonMapper.readTree(payload).get(field);
    if (value == null || !value.isString()) throw new MessageConflict();
    return UUID.fromString(value.asString());
  }

  @Override
  public List<ObjectLocation> getLocationFromPayload(String payload) {
    var locations = new ArrayList<ObjectLocation>();
    this.jsonMapper
        .readTree(payload)
        .forEach(
            node ->
                locations.add(
                    new ObjectLocation(
                        node.get("bucket").asString(), node.get("object").asString())));
    return locations;
  }
}
