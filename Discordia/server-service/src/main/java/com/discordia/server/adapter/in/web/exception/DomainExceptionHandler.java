package com.discordia.server.adapter.in.web.exception;

import static com.discordia.server.adapter.in.web.exception.ProblemDetailFactory.accessDeniedDetail;
import static com.discordia.server.adapter.in.web.exception.ProblemDetailFactory.conflict;
import static com.discordia.server.adapter.in.web.exception.ProblemDetailFactory.forbidden;
import static com.discordia.server.adapter.in.web.exception.ProblemDetailFactory.notFound;
import static com.discordia.server.adapter.in.web.exception.ProblemDetailFactory.of;
import static com.discordia.server.adapter.in.web.exception.ProblemDetailFactory.typed;
import static com.discordia.server.adapter.in.web.exception.ProblemDetailFactory.unprocessable;

import com.discordia.server.adapter.in.web.dto.ProblemDetail;
import com.discordia.server.domain.exception.InvalidUsernameException;
import com.discordia.server.domain.exception.category.CategoryAlreadyExistsException;
import com.discordia.server.domain.exception.category.CategoryNameInvalidException;
import com.discordia.server.domain.exception.category.CategoryNotFoundException;
import com.discordia.server.domain.exception.category.CategoryServerMismatchException;
import com.discordia.server.domain.exception.channel.ChannelAlreadyExistsException;
import com.discordia.server.domain.exception.channel.ChannelNotFoundException;
import com.discordia.server.domain.exception.emoji.EmojiCapacityExceededException;
import com.discordia.server.domain.exception.emoji.EmojiImageFormatInvalidException;
import com.discordia.server.domain.exception.emoji.EmojiImageTooLargeException;
import com.discordia.server.domain.exception.emoji.EmojiNameAlreadyExistsException;
import com.discordia.server.domain.exception.emoji.EmojiNameInvalidException;
import com.discordia.server.domain.exception.emoji.EmojiNotFoundException;
import com.discordia.server.domain.exception.emoji.EmojiStorageUnavailableException;
import com.discordia.server.domain.exception.icon.ServerIconCropInvalidException;
import com.discordia.server.domain.exception.icon.ServerIconImageFormatInvalidException;
import com.discordia.server.domain.exception.icon.ServerIconImageTooLargeException;
import com.discordia.server.domain.exception.icon.ServerIconNotFoundException;
import com.discordia.server.domain.exception.icon.ServerIconStorageUnavailableException;
import com.discordia.server.domain.exception.member.BanNotFoundException;
import com.discordia.server.domain.exception.member.MemberAlreadyBannedException;
import com.discordia.server.domain.exception.member.MemberBannedFromServerException;
import com.discordia.server.domain.exception.member.MemberHierarchyViolationException;
import com.discordia.server.domain.exception.member.MemberNotFoundException;
import com.discordia.server.domain.exception.member.MuteNotFoundException;
import com.discordia.server.domain.exception.member.OwnerCannotBeRemovedFromServerException;
import com.discordia.server.domain.exception.member.OwnerCannotLeaveServerException;
import com.discordia.server.domain.exception.moderation.AuditLogUnavailableException;
import com.discordia.server.domain.exception.ownership.InvalidOwnershipTransferTargetException;
import com.discordia.server.domain.exception.ownership.OwnershipTransferAccessDeniedException;
import com.discordia.server.domain.exception.ownership.OwnershipTransferAlreadyPendingException;
import com.discordia.server.domain.exception.ownership.OwnershipTransferNotFoundException;
import com.discordia.server.domain.exception.ownership.OwnershipTransferNotPendingException;
import com.discordia.server.domain.exception.ownership.OwnershipTransferTargetNotMemberException;
import com.discordia.server.domain.exception.report.MessageDeletionFailedException;
import com.discordia.server.domain.exception.report.ReportAlreadyPendingException;
import com.discordia.server.domain.exception.report.ReportInvalidException;
import com.discordia.server.domain.exception.report.ReportNotFoundException;
import com.discordia.server.domain.exception.role.AdministratorSelfRevocationException;
import com.discordia.server.domain.exception.role.DefaultRoleDeletionException;
import com.discordia.server.domain.exception.role.EveryoneRoleProtectedException;
import com.discordia.server.domain.exception.role.MemberRoleAlreadyAssignedException;
import com.discordia.server.domain.exception.role.MemberRoleNotAssignedException;
import com.discordia.server.domain.exception.role.PermissionInvalidException;
import com.discordia.server.domain.exception.role.RoleAlreadyExistsException;
import com.discordia.server.domain.exception.role.RoleColorInvalidException;
import com.discordia.server.domain.exception.role.RoleHierarchyViolationException;
import com.discordia.server.domain.exception.role.RoleNameInvalidException;
import com.discordia.server.domain.exception.role.RoleNotFoundException;
import com.discordia.server.domain.exception.role.RoleServerMismatchException;
import com.discordia.server.domain.exception.server.InvitationNotFoundException;
import com.discordia.server.domain.exception.server.InvitationUnavailableException;
import com.discordia.server.domain.exception.server.ServerAccessDeniedException;
import com.discordia.server.domain.exception.server.ServerAlreadyExistsException;
import com.discordia.server.domain.exception.server.ServerNotFoundException;
import jakarta.servlet.http.HttpServletRequest;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

/**
 * Traduce las excepciones del dominio a respuestas RFC 9457. Cada excepción del núcleo pertenece a
 * un único agregado, así que un solo advice global cubre todos los adaptadores de entrada sin
 * ambigüedad entre handlers.
 */
@Slf4j
@RestControllerAdvice
public class DomainExceptionHandler {

  /**
   * `type` por defecto de RFC 9457, el que ya conocían los clientes antes de los rechazos nuevos.
   */
  private static final String TYPE_ABOUT_BLANK = "about:blank";

  @ExceptionHandler({
    ServerNotFoundException.class,
    ChannelNotFoundException.class,
    CategoryNotFoundException.class,
    MemberNotFoundException.class,
    BanNotFoundException.class,
    ReportNotFoundException.class,
    RoleNotFoundException.class,
    MemberRoleNotAssignedException.class,
    InvitationNotFoundException.class,
    OwnershipTransferNotFoundException.class,
    EmojiNotFoundException.class,
    ServerIconNotFoundException.class,
    MuteNotFoundException.class
  })
  public ResponseEntity<ProblemDetail> handleNotFound(
      RuntimeException ex, HttpServletRequest request) {
    return notFound(ex.getMessage(), request);
  }

  @ExceptionHandler(InvitationUnavailableException.class)
  public ResponseEntity<ProblemDetail> handleInvitationUnavailable(
      InvitationUnavailableException ex, HttpServletRequest request) {
    return notFound("Invitation unavailable", ex.getMessage(), request);
  }

  @ExceptionHandler({
    ServerAlreadyExistsException.class,
    ChannelAlreadyExistsException.class,
    CategoryAlreadyExistsException.class,
    RoleAlreadyExistsException.class,
    EveryoneRoleProtectedException.class,
    MemberRoleAlreadyAssignedException.class,
    OwnershipTransferAlreadyPendingException.class,
    OwnershipTransferNotPendingException.class,
    OwnerCannotBeRemovedFromServerException.class,
    OwnerCannotLeaveServerException.class,
    MemberAlreadyBannedException.class,
    DefaultRoleDeletionException.class
  })
  public ResponseEntity<ProblemDetail> handleConflict(
      RuntimeException ex, HttpServletRequest request) {
    String type =
        ex instanceof DefaultRoleDeletionException
            ? DefaultRoleDeletionException.PROBLEM_TYPE
            : TYPE_ABOUT_BLANK;
    return conflict(type, ex.getMessage(), request);
  }

  /**
   * Jerarquía y auto-privilegio: 403 con {@code type} propio. Comparten estado con el 403 de falta
   * de permiso, pero el cliente necesita separarlos para no mostrar el mensaje equivocado.
   */
  @ExceptionHandler({
    MemberHierarchyViolationException.class,
    RoleHierarchyViolationException.class
  })
  public ResponseEntity<ProblemDetail> handleHierarchyViolation(
      RuntimeException ex, HttpServletRequest request) {
    String type =
        ex instanceof MemberHierarchyViolationException
            ? MemberHierarchyViolationException.PROBLEM_TYPE
            : RoleHierarchyViolationException.PROBLEM_TYPE;
    return forbidden(type, accessDeniedDetail(ex), request);
  }

  /**
   * Quitarse el {@code administrator} propio: 409 con {@code type} propio. No es falta de permiso
   * sino un conflicto con el estado del servidor, que quedaría sin nadie que pueda administrarlo.
   * El 409 lo comparte con el nombre repetido, así que el type los separa en el cliente.
   */
  @ExceptionHandler(AdministratorSelfRevocationException.class)
  public ResponseEntity<ProblemDetail> handleSelfRevocation(
      AdministratorSelfRevocationException ex, HttpServletRequest request) {
    return conflict(AdministratorSelfRevocationException.PROBLEM_TYPE, ex.getMessage(), request);
  }

  /**
   * Reporte duplicado: 409 con {@code type} propio. El 409 lo comparte con otros conflictos, así
   * que el type lo separa en el cliente para mostrar el mensaje correcto (CA2).
   */
  @ExceptionHandler(ReportAlreadyPendingException.class)
  public ResponseEntity<ProblemDetail> handleReportAlreadyPending(
      ReportAlreadyPendingException ex, HttpServletRequest request) {
    return conflict(ReportAlreadyPendingException.PROBLEM_TYPE, ex.getMessage(), request);
  }

  @ExceptionHandler(MessageDeletionFailedException.class)
  public ResponseEntity<ProblemDetail> handleMessageDeletionFailed(
      MessageDeletionFailedException ex, HttpServletRequest request) {
    return of(HttpStatus.BAD_GATEWAY, ex.getMessage(), request);
  }

  @ExceptionHandler({
    ServerAccessDeniedException.class,
    OwnershipTransferAccessDeniedException.class,
    MemberBannedFromServerException.class
  })
  public ResponseEntity<ProblemDetail> handleForbidden(
      RuntimeException ex, HttpServletRequest request) {
    return forbidden(accessDeniedDetail(ex), request);
  }

  @ExceptionHandler({
    CategoryServerMismatchException.class,
    CategoryNameInvalidException.class,
    InvalidUsernameException.class,
    RoleServerMismatchException.class,
    RoleNameInvalidException.class,
    RoleColorInvalidException.class,
    InvalidOwnershipTransferTargetException.class,
    OwnershipTransferTargetNotMemberException.class,
    PermissionInvalidException.class,
    EmojiNameInvalidException.class,
    ReportInvalidException.class
  })
  public ResponseEntity<ProblemDetail> handleUnprocessable(
      RuntimeException ex, HttpServletRequest request) {
    return unprocessable(ex.getMessage(), request);
  }

  /**
   * Rechazos de la carga de un emoji, cada uno con su {@code type}: el 409 mezcla nombre repetido y
   * capacidad agotada, y el cliente muestra un mensaje distinto para cada causa.
   */
  @ExceptionHandler({EmojiNameAlreadyExistsException.class, EmojiCapacityExceededException.class})
  public ResponseEntity<ProblemDetail> handleEmojiConflict(
      RuntimeException ex, HttpServletRequest request) {
    String type =
        ex instanceof EmojiCapacityExceededException
            ? EmojiCapacityExceededException.PROBLEM_TYPE
            : EmojiNameAlreadyExistsException.PROBLEM_TYPE;
    return conflict(type, ex.getMessage(), request);
  }

  @ExceptionHandler(EmojiImageFormatInvalidException.class)
  public ResponseEntity<ProblemDetail> handleEmojiImageFormat(
      EmojiImageFormatInvalidException ex, HttpServletRequest request) {
    return typed(
        HttpStatus.UNPROCESSABLE_CONTENT,
        EmojiImageFormatInvalidException.PROBLEM_TYPE,
        ex.getMessage(),
        request);
  }

  @ExceptionHandler(EmojiImageTooLargeException.class)
  public ResponseEntity<ProblemDetail> handleEmojiImageTooLarge(
      EmojiImageTooLargeException ex, HttpServletRequest request) {
    return typed(
        HttpStatus.CONTENT_TOO_LARGE,
        EmojiImageTooLargeException.PROBLEM_TYPE,
        ex.getMessage(),
        request);
  }

  /** Rechazos de la carga o el recorte del ícono, con un {@code type} por causa. */
  @ExceptionHandler({
    ServerIconImageFormatInvalidException.class,
    ServerIconCropInvalidException.class
  })
  public ResponseEntity<ProblemDetail> handleServerIconUnprocessable(
      RuntimeException ex, HttpServletRequest request) {
    String type =
        ex instanceof ServerIconCropInvalidException
            ? ServerIconCropInvalidException.PROBLEM_TYPE
            : ServerIconImageFormatInvalidException.PROBLEM_TYPE;
    return typed(HttpStatus.UNPROCESSABLE_CONTENT, type, ex.getMessage(), request);
  }

  @ExceptionHandler(ServerIconImageTooLargeException.class)
  public ResponseEntity<ProblemDetail> handleServerIconImageTooLarge(
      ServerIconImageTooLargeException ex, HttpServletRequest request) {
    return typed(
        HttpStatus.CONTENT_TOO_LARGE,
        ServerIconImageTooLargeException.PROBLEM_TYPE,
        ex.getMessage(),
        request);
  }

  @ExceptionHandler({
    EmojiStorageUnavailableException.class,
    ServerIconStorageUnavailableException.class
  })
  public ResponseEntity<ProblemDetail> handleImageStorageUnavailable(
      RuntimeException ex, HttpServletRequest request) {
    // El cliente solo recibe el 503; la causa (credenciales, firma, configuración) queda en el log.
    log.atWarn()
        .addKeyValue("error.code", "IMAGE_STORAGE_UNAVAILABLE")
        .addKeyValue(
            "error.type", ex.getCause() == null ? null : ex.getCause().getClass().getName())
        .setCause(ex)
        .log("Image storage is unavailable: {}", ex.getMessage());
    return of(HttpStatus.SERVICE_UNAVAILABLE, ex.getMessage(), request);
  }

  @ExceptionHandler(AuditLogUnavailableException.class)
  public ResponseEntity<ProblemDetail> handleAuditLogUnavailable(
      AuditLogUnavailableException ex, HttpServletRequest request) {
    return of(HttpStatus.SERVICE_UNAVAILABLE, "Audit log is temporarily unavailable", request);
  }
}
