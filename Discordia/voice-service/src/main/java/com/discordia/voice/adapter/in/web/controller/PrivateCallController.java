package com.discordia.voice.adapter.in.web.controller;

import com.discordia.voice.adapter.in.web.dto.CallAccessResponse;
import com.discordia.voice.adapter.in.web.dto.CallResponse;
import com.discordia.voice.adapter.in.web.dto.IncomingCallsResponse;
import com.discordia.voice.adapter.in.web.dto.StartCallRequest;
import com.discordia.voice.application.port.in.PrivateCallUseCase;
import com.discordia.voice.domain.model.CallAccess;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** Llamadas privadas 1:1 de voz y video, publicadas por el gateway bajo /api/v1/voice. */
@RestController
@RequestMapping("/api/v1/voice/calls")
@Tag(name = "Llamadas privadas", description = "Llamadas 1:1 dentro de conversaciones directas")
@SecurityRequirement(name = "bearerAuth")
public class PrivateCallController {

  private final PrivateCallUseCase calls;

  public PrivateCallController(PrivateCallUseCase calls) {
    this.calls = calls;
  }

  @PostMapping
  @ResponseStatus(HttpStatus.CREATED)
  @Operation(summary = "Iniciar una llamada en una conversación directa")
  @ApiResponse(
      responseCode = "201",
      description = "Llamada creada, o la existente si ya estaba en ella")
  @ApiResponse(responseCode = "400", description = "Falta la conversación")
  @ApiResponse(responseCode = "403", description = "Alguna de las partes bloqueó a la otra")
  @ApiResponse(
      responseCode = "404",
      description = "La conversación no existe o el usuario no participa")
  @ApiResponse(responseCode = "409", description = "Alguno de los dos ya está en otra llamada")
  @ApiResponse(
      responseCode = "502",
      description = "messaging-service, users-service o LiveKit no respondieron")
  public CallAccessResponse start(
      @Valid @RequestBody StartCallRequest request, @AuthenticationPrincipal Jwt jwt) {
    CallAccess access =
        calls.start(
            request.conversationId(), request.video(), jwt.getSubject(), jwt.getTokenValue());
    return CallAccessResponse.from(access);
  }

  @GetMapping("/incoming")
  @Operation(summary = "Listar las llamadas entrantes que todavía suenan")
  @ApiResponse(responseCode = "200", description = "Llamadas entrantes (0 o 1)")
  public IncomingCallsResponse incoming(@AuthenticationPrincipal Jwt jwt) {
    return new IncomingCallsResponse(
        calls.incoming(jwt.getSubject()).stream().map(CallResponse::from).toList());
  }

  @GetMapping("/current")
  @Operation(summary = "Obtener la llamada abierta del usuario")
  @ApiResponse(responseCode = "200", description = "Llamada abierta del usuario")
  @ApiResponse(responseCode = "204", description = "El usuario no tiene ninguna llamada abierta")
  public ResponseEntity<CallResponse> current(@AuthenticationPrincipal Jwt jwt) {
    return calls
        .current(jwt.getSubject())
        .map(call -> ResponseEntity.ok(CallResponse.from(call)))
        .orElseGet(() -> ResponseEntity.noContent().build());
  }

  @GetMapping("/{callId}")
  @Operation(summary = "Consultar el estado de una llamada")
  @ApiResponse(responseCode = "200", description = "Estado de la llamada")
  @ApiResponse(responseCode = "404", description = "La llamada no existe o el usuario no participa")
  public CallResponse get(@PathVariable UUID callId, @AuthenticationPrincipal Jwt jwt) {
    return CallResponse.from(calls.get(callId, jwt.getSubject()));
  }

  @PostMapping("/{callId}/accept")
  @Operation(summary = "Contestar una llamada entrante")
  @ApiResponse(responseCode = "200", description = "Llamada activa, con acceso a la sala")
  @ApiResponse(responseCode = "404", description = "La llamada no existe o el usuario no participa")
  @ApiResponse(responseCode = "409", description = "No es el destinatario o la llamada ya no suena")
  public CallAccessResponse accept(@PathVariable UUID callId, @AuthenticationPrincipal Jwt jwt) {
    return CallAccessResponse.from(calls.accept(callId, jwt.getSubject()));
  }

  @PostMapping("/{callId}/reject")
  @Operation(summary = "Rechazar una llamada entrante")
  @ApiResponse(responseCode = "200", description = "Llamada rechazada")
  @ApiResponse(responseCode = "404", description = "La llamada no existe o el usuario no participa")
  @ApiResponse(responseCode = "409", description = "No es el destinatario o la llamada ya no suena")
  public CallResponse reject(@PathVariable UUID callId, @AuthenticationPrincipal Jwt jwt) {
    return CallResponse.from(calls.reject(callId, jwt.getSubject()));
  }

  @PostMapping("/{callId}/end")
  @Operation(summary = "Colgar una llamada, sea quien sea el que la cierra")
  @ApiResponse(responseCode = "200", description = "Llamada terminada (idempotente)")
  @ApiResponse(responseCode = "404", description = "La llamada no existe o el usuario no participa")
  public CallResponse end(@PathVariable UUID callId, @AuthenticationPrincipal Jwt jwt) {
    return CallResponse.from(calls.end(callId, jwt.getSubject()));
  }
}
