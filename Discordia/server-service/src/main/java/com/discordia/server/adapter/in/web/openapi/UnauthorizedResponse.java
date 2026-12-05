package com.discordia.server.adapter.in.web.openapi;

import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Respuesta 401 de un endpoint protegido: el token ausente o inválido no produce cuerpo, la
 * seguridad responde antes de entrar al controller.
 */
@Target(ElementType.METHOD)
@Retention(RetentionPolicy.RUNTIME)
@ApiResponse(responseCode = "401", description = "Token ausente o inválido", content = @Content)
public @interface UnauthorizedResponse {}
