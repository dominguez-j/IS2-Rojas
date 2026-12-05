package com.discordia.server.adapter.in.web.exception;

import static com.discordia.server.adapter.in.web.exception.ProblemDetailFactory.conflict;
import static com.discordia.server.adapter.in.web.exception.ProblemDetailFactory.of;
import static com.discordia.server.adapter.in.web.exception.ProblemDetailFactory.unprocessable;

import com.discordia.server.adapter.in.web.dto.ProblemDetail;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.ConstraintViolationException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.HttpMediaTypeNotSupportedException;
import org.springframework.web.HttpRequestMethodNotSupportedException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.multipart.MultipartException;

/** Traduce los errores del framework de Spring a respuestas RFC 9457. */
@RestControllerAdvice
public class GlobalExceptionHandler {

  private static final String INVALID_CONTENT = "Invalid request content or validation error";
  private static final String INTEGRITY_CONFLICT =
      "The request conflicts with the current state of the resource";
  private static final String MALFORMED_PARAMETER = "Malformed path or query parameter";
  private static final String UNSUPPORTED_CONTENT = "Unsupported or malformed request content type";

  @ExceptionHandler({
    MethodArgumentNotValidException.class,
    HttpMessageNotReadableException.class,
    ConstraintViolationException.class
  })
  public ResponseEntity<ProblemDetail> handleValidationExceptions(
      Exception ex, HttpServletRequest request) {
    return unprocessable(INVALID_CONTENT, request);
  }

  /**
   * Un parámetro de path o query que no se puede convertir al tipo declarado (por ejemplo un UUID
   * mal formado) es una petición malformada: 400, el código que OpenAPI documenta en toda
   * operación.
   */
  @ExceptionHandler(MethodArgumentTypeMismatchException.class)
  public ResponseEntity<ProblemDetail> handleTypeMismatch(
      MethodArgumentTypeMismatchException ex, HttpServletRequest request) {
    return of(HttpStatus.BAD_REQUEST, MALFORMED_PARAMETER, request);
  }

  @ExceptionHandler(DataIntegrityViolationException.class)
  public ResponseEntity<ProblemDetail> handleDataIntegrityViolation(
      DataIntegrityViolationException ex, HttpServletRequest request) {
    return conflict(INTEGRITY_CONFLICT, request);
  }

  @ExceptionHandler({MultipartException.class, HttpMediaTypeNotSupportedException.class})
  public ResponseEntity<ProblemDetail> handleUnsupportedMediaType(
      Exception ex, HttpServletRequest request) {
    return of(HttpStatus.UNSUPPORTED_MEDIA_TYPE, UNSUPPORTED_CONTENT, request);
  }

  @ExceptionHandler(HttpRequestMethodNotSupportedException.class)
  public ResponseEntity<ProblemDetail> handleMethodNotSupported(
      HttpRequestMethodNotSupportedException ex, HttpServletRequest request) {
    return of(HttpStatus.METHOD_NOT_ALLOWED, ex.getMessage(), request);
  }
}
