package com.discordia.user.adapter.in.web.controller;

import com.discordia.user.adapter.in.web.dto.FederatedIdentityVerificationRequest;
import com.discordia.user.adapter.in.web.dto.IdentityVerificationRequest;
import com.discordia.user.adapter.in.web.dto.IdentityVerificationResponse;
import com.discordia.user.adapter.in.web.dto.PinIdentityVerificationRequest;
import com.discordia.user.adapter.in.web.dto.TwoFactorIdentityVerificationRequest;
import com.discordia.user.adapter.in.web.dto.TwoFactorIdentityVerificationResponse;
import com.discordia.user.adapter.in.web.openapi.InternalIdentityOperation;
import com.discordia.user.adapter.in.web.openapi.ProblemResponse;
import com.discordia.user.application.command.FederatedLoginCommand;
import com.discordia.user.application.command.VerifyDevicePinCommand;
import com.discordia.user.application.command.VerifyIdentityCommand;
import com.discordia.user.application.command.VerifyTwoFactorCommand;
import com.discordia.user.application.port.in.FederatedLoginUseCase;
import com.discordia.user.application.port.in.VerifyDevicePinUseCase;
import com.discordia.user.application.port.in.VerifyIdentityUseCase;
import com.discordia.user.application.port.in.VerifyTwoFactorUseCase;
import com.discordia.user.application.result.TwoFactorVerification;
import com.discordia.user.application.result.VerifiedIdentity;
import com.discordia.user.domain.model.valueObject.Username;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

@RestController
@Tag(
    name = "Internal Identity",
    description = "Verificación de identidad consumida internamente por el API Gateway.")
@RequiredArgsConstructor
public class InternalIdentityController {

  private final VerifyIdentityUseCase verifyIdentityUseCase;
  private final FederatedLoginUseCase federatedLoginUseCase;
  private final VerifyDevicePinUseCase verifyDevicePinUseCase;
  private final VerifyTwoFactorUseCase verifyTwoFactorUseCase;

  @PostMapping("/internal/identity/verify")
  @InternalIdentityOperation(
      summary = "Verificar credenciales locales",
      description =
          "Valida email o username y contraseña contra el dominio y devuelve la identidad "
              + "asociada. Requiere la credencial interna compartida con el gateway.")
  @ApiResponse(
      responseCode = "200",
      description = "Identidad verificada",
      content =
          @Content(
              mediaType = "application/json",
              schema = @Schema(implementation = IdentityVerificationResponse.class)))
  @ApiResponse(
      responseCode = "401",
      description = "Credencial interna o credenciales inválidas",
      content = @Content)
  @ProblemResponse(code = "422", description = "El request contiene datos inválidos")
  public ResponseEntity<IdentityVerificationResponse> verify(
      @Valid @RequestBody IdentityVerificationRequest request) {
    VerifiedIdentity identity =
        verifyIdentityUseCase.execute(
            new VerifyIdentityCommand(request.identifier(), request.password()));
    return ResponseEntity.ok(IdentityVerificationResponse.from(identity));
  }

  @PostMapping("/internal/identity/federated")
  @Operation(
      summary = "Verificar identidad federada",
      description =
          "Valida un token de identidad emitido por un proveedor federado y resuelve la cuenta "
              + "local asociada.")
  @ApiResponse(
      responseCode = "200",
      description = "Identidad federada verificada",
      content =
          @Content(
              mediaType = "application/json",
              schema = @Schema(implementation = IdentityVerificationResponse.class)))
  @ProblemResponse(code = "401", description = "Identidad federada inválida o email no verificado")
  @ProblemResponse(code = "422", description = "El request contiene datos inválidos")
  @ProblemResponse(code = "502", description = "El proveedor federado no está disponible")
  public ResponseEntity<IdentityVerificationResponse> verifyFederated(
      @Valid @RequestBody FederatedIdentityVerificationRequest request) {
    VerifiedIdentity identity =
        federatedLoginUseCase.execute(
            new FederatedLoginCommand(request.provider(), request.idToken()));
    return ResponseEntity.ok(IdentityVerificationResponse.from(identity));
  }

  @PostMapping("/internal/identity/pin")
  @InternalIdentityOperation(
      summary = "Verificar ingreso con PIN",
      description =
          "Valida el PIN contra el dispositivo que lo configuró y devuelve la identidad asociada. "
              + "Tras 5 intentos fallidos bloquea el PIN de ese dispositivo durante 5 minutos.")
  @ApiResponse(
      responseCode = "200",
      description = "Identidad verificada",
      content =
          @Content(
              mediaType = "application/json",
              schema = @Schema(implementation = IdentityVerificationResponse.class)))
  @ApiResponse(
      responseCode = "401",
      description = "Credencial interna inválida, PIN incorrecto o dispositivo no reconocido",
      content = @Content)
  @ProblemResponse(
      code = "423",
      description =
          "PIN bloqueado por intentos fallidos; el header Retry-After indica los segundos")
  @ProblemResponse(code = "422", description = "El request contiene datos inválidos")
  public ResponseEntity<IdentityVerificationResponse> verifyPin(
      @Valid @RequestBody PinIdentityVerificationRequest request) {
    VerifiedIdentity identity =
        verifyDevicePinUseCase.execute(
            new VerifyDevicePinCommand(request.deviceId(), request.deviceSecret(), request.pin()));
    return ResponseEntity.ok(IdentityVerificationResponse.from(identity));
  }

  @PostMapping("/internal/identity/two-factor")
  @InternalIdentityOperation(
      summary = "Verificar el segundo factor del login",
      description =
          "Segundo paso del login con contraseña cuando la cuenta tiene 2FA. Acepta un código TOTP "
              + "o un código de recuperación, que queda invalidado al usarse. El gateway lleva "
              + "la cuenta de intentos del desafío.")
  @ApiResponse(
      responseCode = "200",
      description = "Segundo factor verificado",
      content =
          @Content(
              mediaType = "application/json",
              schema = @Schema(implementation = TwoFactorIdentityVerificationResponse.class)))
  @ApiResponse(
      responseCode = "401",
      description = "Credencial interna inválida",
      content = @Content)
  @ProblemResponse(
      code = "400",
      description = "Código incorrecto, vencido, ya usado o cuenta sin 2FA activo")
  @ProblemResponse(code = "422", description = "El request contiene datos inválidos")
  public ResponseEntity<TwoFactorIdentityVerificationResponse> verifyTwoFactor(
      @Valid @RequestBody TwoFactorIdentityVerificationRequest request) {
    TwoFactorVerification verification =
        verifyTwoFactorUseCase.execute(
            new VerifyTwoFactorCommand(new Username(request.username()), request.code()));
    VerifiedIdentity identity = verification.identity();
    return ResponseEntity.ok(
        new TwoFactorIdentityVerificationResponse(
            identity.username().value(),
            identity.platformRole().name(),
            verification.recoveryCodeUsed(),
            verification.remainingRecoveryCodes()));
  }
}
