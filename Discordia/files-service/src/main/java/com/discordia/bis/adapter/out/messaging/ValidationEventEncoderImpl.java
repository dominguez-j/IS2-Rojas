package com.discordia.bis.adapter.out.messaging;

import com.discordia.bis.application.model.valueObject.ValidationEvent;
import com.discordia.bis.application.port.out.ValidationEventEncoder;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;
import tools.jackson.databind.json.JsonMapper;

@Component
@RequiredArgsConstructor
@ConditionalOnProperty(name = "bis.validation.enabled", havingValue = "true")
public final class ValidationEventEncoderImpl implements ValidationEventEncoder {
  private final ValidationMessageMapper mapper;
  private final JsonMapper json;

  @Override
  public String encode(ValidationEvent event) {
    return json.writeValueAsString(mapper.toMessage(event));
  }
}
