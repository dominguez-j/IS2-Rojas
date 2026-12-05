package com.discordia.server.adapter.in.web.openapi;

import com.discordia.server.configuration.OpenApiConfiguration;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;
import org.springframework.core.annotation.AliasFor;

/**
 * {@link Operation} de un endpoint que exige un JWT del usuario. Evita repetir el nombre del
 * esquema de seguridad, que si no queda como literal en cada método.
 */
@Target(ElementType.METHOD)
@Retention(RetentionPolicy.RUNTIME)
@Operation(security = @SecurityRequirement(name = OpenApiConfiguration.BEARER_AUTH))
public @interface BearerOperation {

  @AliasFor(annotation = Operation.class, attribute = "summary")
  String summary();

  @AliasFor(annotation = Operation.class, attribute = "description")
  String description();
}
