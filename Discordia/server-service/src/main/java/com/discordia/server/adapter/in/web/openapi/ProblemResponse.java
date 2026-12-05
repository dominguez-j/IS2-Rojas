package com.discordia.server.adapter.in.web.openapi;

import com.discordia.server.adapter.in.web.dto.ProblemDetail;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import java.lang.annotation.ElementType;
import java.lang.annotation.Repeatable;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;
import org.springframework.core.annotation.AliasFor;

/**
 * Declara una respuesta de error cuyo cuerpo es {@link ProblemDetail} (RFC 9457). Centraliza el
 * bloque {@code content} que de otro modo se repite en cada endpoint.
 *
 * <p>Ejemplo: {@code @ProblemResponse(code = "404", description = "No existe el servidor")}
 */
@Target(ElementType.METHOD)
@Retention(RetentionPolicy.RUNTIME)
@Repeatable(ProblemResponses.class)
@ApiResponse(
    content =
        @Content(
            mediaType = "application/json",
            schema = @Schema(implementation = ProblemDetail.class)))
public @interface ProblemResponse {

  @AliasFor(annotation = ApiResponse.class, attribute = "responseCode")
  String code();

  @AliasFor(annotation = ApiResponse.class, attribute = "description")
  String description();
}
