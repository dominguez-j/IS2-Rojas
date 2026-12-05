package com.discordia.user.adapter.in.web.exception;

import com.discordia.user.adapter.in.web.dto.ProblemDetail;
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

  public static ResponseEntity<ProblemDetail> unauthorized(
      String detail, HttpServletRequest request) {
    return of(HttpStatus.UNAUTHORIZED, detail, request);
  }

  public static ResponseEntity<ProblemDetail> forbidden(String detail, HttpServletRequest request) {
    return of(HttpStatus.FORBIDDEN, detail, request);
  }

  public static ResponseEntity<ProblemDetail> notFound(String detail, HttpServletRequest request) {
    return of(HttpStatus.NOT_FOUND, detail, request);
  }

  public static ResponseEntity<ProblemDetail> conflict(String detail, HttpServletRequest request) {
    return of(HttpStatus.CONFLICT, detail, request);
  }

  public static ResponseEntity<ProblemDetail> locked(String detail, HttpServletRequest request) {
    return of(HttpStatus.LOCKED, detail, request);
  }

  public static ResponseEntity<ProblemDetail> badGateway(
      String detail, HttpServletRequest request) {
    return of(HttpStatus.BAD_GATEWAY, detail, request);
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

  /** Los thrown de autorización pueden llegar sin mensaje; se cae a un texto legible. */
  public static String accessDeniedDetail(Throwable ex) {
    String message = ex.getMessage();
    return message != null ? message : ACCESS_DENIED_DETAIL;
  }
}
