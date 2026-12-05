package com.discordia.user.configuration.avatar;

import io.swagger.v3.oas.models.media.Schema;
import java.util.LinkedHashSet;
import java.util.List;
import org.springdoc.core.customizers.GlobalOpenApiCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** Hace explícitos los grupos opcionales y defaults que springdoc no conserva al resolver refs. */
@Configuration
public class AvatarCropOpenApiConfiguration {
  @Bean
  GlobalOpenApiCustomizer avatarCropSchemas() {
    return api -> {
      if (api.getComponents() == null || api.getComponents().getSchemas() == null) return;
      var schemas = api.getComponents().getSchemas();
      for (String name :
          List.of("AvatarCropResponse", "AvatarCropRequest", "AvatarCropUpdateRequest")) {
        Schema<?> schema = schemas.get(name);
        if (schema == null) continue;
        schema.setTypes(new LinkedHashSet<>(List.of("object", "null")));
        if (name.equals("AvatarCropResponse")) continue;
        for (String field : List.of("centerX", "centerY", "radius")) {
          var property = schema.getProperties().get(field);
          if (property == null) continue;
          property.setTypes(new LinkedHashSet<>(List.of("integer", "null")));
          property.setDescription(
              field.equals("radius")
                  ? "Omitido o null: máximo radio que cabe según el centro y dimensiones declarados."
                  : "Omitido o null: 5000 (mitad del lado). Escala entera 0..10000.");
        }
      }
    };
  }
}
