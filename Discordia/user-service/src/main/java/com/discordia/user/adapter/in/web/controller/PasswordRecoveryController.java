package com.discordia.user.adapter.in.web.controller;

import com.discordia.user.adapter.in.web.dto.PasswordRecoveryRequest;
import com.discordia.user.adapter.in.web.dto.ResetPasswordRequest;
import com.discordia.user.adapter.in.web.openapi.ProblemResponse;
import com.discordia.user.application.command.RequestPasswordRecoveryCommand;
import com.discordia.user.application.command.ResetPasswordCommand;
import com.discordia.user.application.port.in.RequestPasswordRecoveryUseCase;
import com.discordia.user.application.port.in.ResetPasswordUseCase;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/users/")
@RequiredArgsConstructor
@Tag(
    name = "Password Recovery",
    description = "Inicio y resolución del flujo de recuperación de contraseña.")
public class PasswordRecoveryController {
  private final RequestPasswordRecoveryUseCase requestRecovery;
  private final ResetPasswordUseCase resetPassword;

  @PostMapping("/password-recovery-requests")
  @Operation(
      summary = "Solicitar recuperación de contraseña",
      description =
          "Registra una solicitud de recuperación y encola el envío de un email con el token. La "
              + "respuesta es siempre 202 para no revelar si el email está registrado.")
  @ApiResponse(responseCode = "202", description = "Solicitud aceptada")
  @ProblemResponse(code = "422", description = "El email tiene un formato inválido")
  public ResponseEntity<Void> request(@Valid @RequestBody PasswordRecoveryRequest request) {
    requestRecovery.execute(new RequestPasswordRecoveryCommand(request.email()));
    return ResponseEntity.accepted().build();
  }

  @PostMapping("/password-resets")
  @Operation(
      summary = "Restablecer contraseña",
      description =
          "Consume el token de recuperación y actualiza la contraseña de la cuenta asociada.")
  @ApiResponse(responseCode = "204", description = "Contraseña restablecida")
  @ProblemResponse(code = "400", description = "Token de recuperación inválido o expirado")
  @ProblemResponse(code = "422", description = "El request contiene datos inválidos")
  public ResponseEntity<Void> reset(@Valid @RequestBody ResetPasswordRequest request) {
    resetPassword.execute(new ResetPasswordCommand(request.token(), request.newPassword()));
    return ResponseEntity.noContent().build();
  }
}
