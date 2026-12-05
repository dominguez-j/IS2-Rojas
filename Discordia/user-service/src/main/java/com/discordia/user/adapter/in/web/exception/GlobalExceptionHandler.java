package com.discordia.user.adapter.in.web.exception;

import static com.discordia.user.adapter.in.web.exception.ProblemDetailFactory.of;

import com.discordia.user.adapter.in.web.dto.ProblemDetail;
import jakarta.servlet.http.HttpServletRequest;
import java.sql.SQLException;
import java.util.Locale;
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

/**
 * Traduce los errores del framework de Spring a respuestas RFC 9457. Las excepciones del dominio
 * las cubre {@link DomainExceptionHandler}.
 */
@RestControllerAdvice
public class GlobalExceptionHandler {

  private static final String INVALID_CONTENT = "Invalid request content";
  private static final String INTEGRITY_CONFLICT = "Unexpected data integrity violation";
  private static final String UNIQUE_VIOLATION = "Email or username already in use";
  private static final String UNSUPPORTED_CONTENT = "Unsupported or malformed request content type";

  @ExceptionHandler({
    MethodArgumentNotValidException.class,
    MethodArgumentTypeMismatchException.class,
    HttpMessageNotReadableException.class
  })
  public ResponseEntity<ProblemDetail> handleValidationExceptions(
      Exception ex, HttpServletRequest request) {
    return of(HttpStatus.UNPROCESSABLE_CONTENT, "Bad Request", INVALID_CONTENT, request);
  }

  @ExceptionHandler(DataIntegrityViolationException.class)
  public ResponseEntity<ProblemDetail> handleDataIntegrityViolation(
      DataIntegrityViolationException ex, HttpServletRequest request) {
    if (!isUniqueViolation(ex)) {
      return of(HttpStatus.INTERNAL_SERVER_ERROR, INTEGRITY_CONFLICT, request);
    }
    return of(HttpStatus.CONFLICT, uniqueViolationDetail(ex), request);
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

  private boolean isUniqueViolation(Throwable throwable) {
    for (Throwable cause = throwable; cause != null; cause = cause.getCause()) {
      if (cause instanceof SQLException sqlException
          && "23505".equals(sqlException.getSQLState())) {
        return true;
      }
    }
    return false;
  }

  private String uniqueViolationDetail(Throwable throwable) {
    StringBuilder messages = new StringBuilder();
    for (Throwable cause = throwable; cause != null; cause = cause.getCause()) {
      if (cause.getMessage() != null) {
        messages.append(cause.getMessage()).append(' ');
      }
    }
    String combined = messages.toString().toLowerCase(Locale.ROOT);
    int statementIndex = combined.indexOf("sql statement");
    if (statementIndex >= 0) {
      combined = combined.substring(0, statementIndex);
    }
    if (combined.contains("email")) {
      return "Email already in use";
    }
    if (combined.contains("username")) {
      return "Username already in use";
    }
    return UNIQUE_VIOLATION;
  }
}
