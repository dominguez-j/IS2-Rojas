package com.discordia.server.configuration;

import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.Operation;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.responses.ApiResponse;
import io.swagger.v3.oas.models.responses.ApiResponses;
import io.swagger.v3.oas.models.security.SecurityScheme;
import io.swagger.v3.oas.models.servers.Server;
import java.util.List;
import org.springdoc.core.customizers.GlobalOpenApiCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class OpenApiConfiguration {
  public static final String BEARER_AUTH = "bearerAuth";
  public static final String INTERNAL_SERVICE_AUTH = "internalService";

  @Bean
  OpenAPI serverServiceOpenApi() {
    return new OpenAPI()
        .info(
            new Info()
                .title("Discordia Server Service API")
                .version("v1")
                .description(
                    "API para administrar servidores, canales, invitaciones y miembros de "
                        + "Discordia."))
        .servers(
            List.of(
                new Server().url("/").description("Prefijo público expuesto por el API Gateway")))
        .components(
            new Components()
                .addSecuritySchemes(
                    BEARER_AUTH,
                    new SecurityScheme()
                        .type(SecurityScheme.Type.HTTP)
                        .scheme("bearer")
                        .bearerFormat("JWT"))
                .addSecuritySchemes(
                    INTERNAL_SERVICE_AUTH,
                    new SecurityScheme()
                        .type(SecurityScheme.Type.APIKEY)
                        .in(SecurityScheme.In.HEADER)
                        .name("Authorization")
                        .description(
                            "Credencial interna 'Internal <secreto>' compartida con Messaging.")));
  }

  /**
   * Inyecta en toda operación el 400 de Spring, que es el mismo para todos los endpoints: la
   * petición malformada no depende de la operación. El resto de los errores se declara en el
   * controller con las anotaciones compuestas de {@code adapter/in/web/openapi}, porque su
   * significado sí depende del endpoint.
   */
  @Bean
  GlobalOpenApiCustomizer malformedRequestResponseCustomizer() {
    return openApi -> {
      if (openApi.getPaths() == null) {
        return;
      }
      ApiResponse badRequest =
          new ApiResponse().description("Solicitud malformada (encabezado o path inválido)");
      openApi
          .getPaths()
          .values()
          .forEach(
              pathItem ->
                  pathItem
                      .readOperations()
                      .forEach(operation -> addIfAbsent(operation, badRequest)));
    };
  }

  private static void addIfAbsent(Operation operation, ApiResponse badRequest) {
    ApiResponses responses = operation.getResponses();
    if (responses == null) {
      responses = new ApiResponses();
      operation.setResponses(responses);
    }
    if (!responses.containsKey("400")) {
      responses.addApiResponse("400", badRequest);
    }
  }
}
