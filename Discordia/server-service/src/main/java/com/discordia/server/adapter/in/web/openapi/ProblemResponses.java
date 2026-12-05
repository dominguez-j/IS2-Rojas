package com.discordia.server.adapter.in.web.openapi;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/** Contenedor de {@link ProblemResponse} para poder repetir la anotación en un mismo método. */
@Target(ElementType.METHOD)
@Retention(RetentionPolicy.RUNTIME)
public @interface ProblemResponses {

  ProblemResponse[] value();
}
