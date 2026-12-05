package com.discordia.user.adapter.in.web.mapper;

import tools.jackson.core.JsonParser;
import tools.jackson.core.JsonToken;
import tools.jackson.databind.DeserializationContext;
import tools.jackson.databind.deser.std.StdDeserializer;

/** Impide truncar decimales o convertir strings a enteros en datos geométricos. */
public final class CropIntegerDeserializer extends StdDeserializer<Integer> {
  public CropIntegerDeserializer() {
    super(Integer.class);
  }

  @Override
  public Integer deserialize(JsonParser parser, DeserializationContext context) {
    if (!parser.hasToken(JsonToken.VALUE_NUMBER_INT))
      return (Integer) context.handleUnexpectedToken(Integer.class, parser);
    return parser.getIntValue();
  }
}
