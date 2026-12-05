package com.discordia.server.adapter.in.web.exception;

import com.discordia.server.adapter.in.web.dto.ProblemDetail;
import jakarta.servlet.http.HttpServletRequest;
import java.time.Instant;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;

/**
 * Construye las respuestas RFC 9457 del adaptador de entrada. Es una utilidad sin dependencias para
 * que los {@code @RestControllerAdvice} la usen sin inyectar beans: las slices {@code @WebMvcTest}
 * solo registran los advice, no los {@code @Component} del servicio.
 */
public final class ProblemDetailFactory {

  private static final String TYPE = "about:blank";
  private static final String ACCESS_DENIED_DETAIL = "Access denied";

  private ProblemDetailFactory() {}

  public static ResponseEntity<ProblemDetail> notFound(String detail, HttpServletRequest request) {
    return of(HttpStatus.NOT_FOUND, detail, request);
  }

  public static ResponseEntity<ProblemDetail> notFound(
      String title, String detail, HttpServletRequest request) {
    return of(HttpStatus.NOT_FOUND, title, detail, request);
  }

  public static ResponseEntity<ProblemDetail> conflict(String detail, HttpServletRequest request) {
    return of(HttpStatus.CONFLICT, detail, request);
  }

  public static ResponseEntity<ProblemDetail> forbidden(String detail, HttpServletRequest request) {
    return of(HttpStatus.FORBIDDEN, detail, request);
  }

  /**
   * Conflict con un {@code type} propio, para cuando el 409 mezcla dos causas distintas y el
   * cliente las separa por el {@code type} en vez de por el estado.
   */
  public static ResponseEntity<ProblemDetail> conflict(
      String type, String detail, HttpServletRequest request) {
    ProblemDetail problem =
        new ProblemDetail(
            type,
            HttpStatus.CONFLICT.getReasonPhrase(),
            HttpStatus.CONFLICT.value(),
            detail,
            request.getRequestURI(),
            Instant.now());
    return ResponseEntity.status(HttpStatus.CONFLICT).body(problem);
  }

  /**
   * Forbidden con un {@code type} propio para que el cliente distinga este problema de un 403
   * genérico. Hace falta cuando dos causas distintas comparten estado pero piden mensajes
   * distintos: sin el {@code type} el cliente solo ve 403 y muestra el mensaje del otro caso.
   */
  public static ResponseEntity<ProblemDetail> forbidden(
      String type, String detail, HttpServletRequest request) {
    ProblemDetail problem =
        new ProblemDetail(
            type,
            HttpStatus.FORBIDDEN.getReasonPhrase(),
            HttpStatus.FORBIDDEN.value(),
            detail,
            request.getRequestURI(),
            Instant.now());
    return ResponseEntity.status(HttpStatus.FORBIDDEN).body(problem);
  }

  public static ResponseEntity<ProblemDetail> unprocessable(
      String detail, HttpServletRequest request) {
    return of(HttpStatus.UNPROCESSABLE_CONTENT, detail, request);
  }

  public static ResponseEntity<ProblemDetail> of(
      HttpStatus status, String detail, HttpServletRequest request) {
    return of(status, status.getReasonPhrase(), detail, request);
  }

  public static ResponseEntity<ProblemDetail> of(
      HttpStatus status, String title, String detail, HttpServletRequest request) {
    ProblemDetail problem =
        new ProblemDetail(
            TYPE, title, status.value(), detail, request.getRequestURI(), Instant.now());
    return ResponseEntity.status(status).body(problem);
  }

  /**
   * Respuesta con un {@code type} propio para cualquier estado, cuando el cliente necesita la
   * causa.
   */
  public static ResponseEntity<ProblemDetail> typed(
      HttpStatus status, String type, String detail, HttpServletRequest request) {
    ProblemDetail problem =
        new ProblemDetail(
            type,
            status.getReasonPhrase(),
            status.value(),
            detail,
            request.getRequestURI(),
            Instant.now());
    return ResponseEntity.status(status).body(problem);
  }

  /** Los thrown de autorización pueden llegar sin mensaje; se cae a un texto legible. */
  public static String accessDeniedDetail(Throwable ex) {
    String message = ex.getMessage();
    return message != null ? message : ACCESS_DENIED_DETAIL;
  }
}
