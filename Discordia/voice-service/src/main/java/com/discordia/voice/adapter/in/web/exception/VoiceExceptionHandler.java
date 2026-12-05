package com.discordia.voice.adapter.in.web.exception;

import com.discordia.voice.domain.exception.CallBlockedException;
import com.discordia.voice.domain.exception.CallConflictException;
import com.discordia.voice.domain.exception.CallNotFoundException;
import com.discordia.voice.domain.exception.ConversationNotFoundException;
import com.discordia.voice.domain.exception.NotServerMemberException;
import com.discordia.voice.domain.exception.UpstreamUnavailableException;
import com.discordia.voice.domain.exception.VoiceChannelNotFoundException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

/** Traduce los errores de dominio a respuestas RFC 9457 (Problem Details). */
@RestControllerAdvice
public class VoiceExceptionHandler {

  @ExceptionHandler(NotServerMemberException.class)
  ProblemDetail notMember(NotServerMemberException error) {
    return ProblemDetail.forStatusAndDetail(HttpStatus.FORBIDDEN, error.getMessage());
  }

  @ExceptionHandler(VoiceChannelNotFoundException.class)
  ProblemDetail channelNotFound(VoiceChannelNotFoundException error) {
    return ProblemDetail.forStatusAndDetail(HttpStatus.NOT_FOUND, error.getMessage());
  }

  @ExceptionHandler(ConversationNotFoundException.class)
  ProblemDetail conversationNotFound(ConversationNotFoundException error) {
    return ProblemDetail.forStatusAndDetail(HttpStatus.NOT_FOUND, error.getMessage());
  }

  @ExceptionHandler(CallNotFoundException.class)
  ProblemDetail callNotFound(CallNotFoundException error) {
    return ProblemDetail.forStatusAndDetail(HttpStatus.NOT_FOUND, error.getMessage());
  }

  @ExceptionHandler(CallConflictException.class)
  ProblemDetail callConflict(CallConflictException error) {
    return ProblemDetail.forStatusAndDetail(HttpStatus.CONFLICT, error.getMessage());
  }

  @ExceptionHandler(CallBlockedException.class)
  ProblemDetail callBlocked(CallBlockedException error) {
    return ProblemDetail.forStatusAndDetail(HttpStatus.FORBIDDEN, error.getMessage());
  }

  @ExceptionHandler(UpstreamUnavailableException.class)
  ProblemDetail upstreamUnavailable(UpstreamUnavailableException error) {
    return ProblemDetail.forStatusAndDetail(HttpStatus.BAD_GATEWAY, error.getMessage());
  }
}
