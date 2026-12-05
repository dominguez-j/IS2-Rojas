package com.discordia.user.adapter.in.web.controller;

import com.discordia.user.adapter.in.web.dto.ConfirmTwoFactorRequest;
import com.discordia.user.adapter.in.web.dto.RecoveryCodesResponse;
import com.discordia.user.adapter.in.web.dto.TwoFactorPasswordRequest;
import com.discordia.user.adapter.in.web.dto.TwoFactorSetupResponse;
import com.discordia.user.adapter.in.web.dto.TwoFactorStatusResponse;
import com.discordia.user.adapter.in.web.openapi.BearerOperation;
import com.discordia.user.adapter.in.web.openapi.ProblemResponse;
import com.discordia.user.adapter.in.web.openapi.UnauthorizedResponse;
import com.discordia.user.application.command.ConfirmTwoFactorCommand;
import com.discordia.user.application.command.TwoFactorPasswordCommand;
import com.discordia.user.application.port.in.ConfirmTwoFactorUseCase;
import com.discordia.user.application.port.in.DisableTwoFactorUseCase;
import com.discordia.user.application.port.in.GetTwoFactorStatusUseCase;
import com.discordia.user.application.port.in.RegenerateRecoveryCodesUseCase;
import com.discordia.user.application.port.in.StartTwoFactorSetupUseCase;
import com.discordia.user.application.result.RecoveryCodes;
import com.discordia.user.application.result.TwoFactorSetup;
import com.discordia.user.application.result.TwoFactorStatus;
import com.discordia.user.domain.model.valueObject.Username;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.security.Principal;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/users/me/two-factor")
@RequiredArgsConstructor
@Tag(name = "Two-factor", description = "Segundo factor de autenticación (TOTP).")
public class TwoFactorController {
  private final GetTwoFactorStatusUseCase getStatus;
  private final StartTwoFactorSetupUseCase startSetup;
  private final ConfirmTwoFactorUseCase confirm;
  private final RegenerateRecoveryCodesUseCase regenerateRecoveryCodes;
  private final DisableTwoFactorUseCase disable;

  @GetMapping
  @BearerOperation(
      summary = "Consultar el estado del segundo factor",
      description =
          "Indica si la cuenta tiene 2FA activo y cuántos códigos de recuperación quedan.")
  @ApiResponse(
      responseCode = "200",
      description = "Estado del segundo factor",
      content =
          @Content(
              mediaType = "application/json",
              schema = @Schema(implementation = TwoFactorStatusResponse.class)))
  @UnauthorizedResponse
  public ResponseEntity<TwoFactorStatusResponse> status(Principal principal) {
    TwoFactorStatus status = getStatus.execute(new Username(principal.getName()));
    return ResponseEntity.ok(
        new TwoFactorStatusResponse(status.enabled(), status.remainingRecoveryCodes()));
  }

  @PostMapping("/setup")
  @BearerOperation(
      summary = "Iniciar la activación del segundo factor",
      description =
          "Genera un secreto TOTP pendiente de confirmar. Repetir la llamada antes de confirmar "
              + "reemplaza el secreto anterior.")
  @ApiResponse(
      responseCode = "201",
      description = "Secreto generado",
      content =
          @Content(
              mediaType = "application/json",
              schema = @Schema(implementation = TwoFactorSetupResponse.class)))
  @UnauthorizedResponse
  @ProblemResponse(code = "404", description = "La cuenta autenticada no existe o no está activa")
  @ProblemResponse(
      code = "409",
      description = "El 2FA ya está activo o la cuenta no tiene contraseña (solo Google)")
  public ResponseEntity<TwoFactorSetupResponse> setup(Principal principal) {
    TwoFactorSetup setup = startSetup.execute(new Username(principal.getName()));
    return ResponseEntity.status(HttpStatus.CREATED)
        .body(new TwoFactorSetupResponse(setup.secret(), setup.otpauthUri()));
  }

  @PostMapping("/confirmation")
  @BearerOperation(
      summary = "Confirmar la activación del segundo factor",
      description =
          "Activa el 2FA si el código coincide con el secreto pendiente y devuelve los códigos "
              + "de recuperación, que no se vuelven a mostrar.")
  @ApiResponse(
      responseCode = "200",
      description = "2FA activado",
      content =
          @Content(
              mediaType = "application/json",
              schema = @Schema(implementation = RecoveryCodesResponse.class)))
  @UnauthorizedResponse
  @ProblemResponse(code = "400", description = "El código es incorrecto o venció")
  @ProblemResponse(code = "404", description = "La cuenta autenticada no existe o no está activa")
  @ProblemResponse(code = "409", description = "No hay una activación pendiente")
  @ProblemResponse(code = "422", description = "El código no tiene 6 dígitos")
  public ResponseEntity<RecoveryCodesResponse> confirm(
      @Valid @RequestBody ConfirmTwoFactorRequest request, Principal principal) {
    RecoveryCodes codes =
        confirm.execute(
            new ConfirmTwoFactorCommand(new Username(principal.getName()), request.code()));
    return ResponseEntity.ok(new RecoveryCodesResponse(codes.codes()));
  }

  @PostMapping("/recovery-codes")
  @BearerOperation(
      summary = "Regenerar los códigos de recuperación",
      description =
          "Reemplaza la lista completa: los códigos anteriores dejan de servir. Requiere la "
              + "contraseña.")
  @ApiResponse(
      responseCode = "200",
      description = "Códigos regenerados",
      content =
          @Content(
              mediaType = "application/json",
              schema = @Schema(implementation = RecoveryCodesResponse.class)))
  @UnauthorizedResponse
  @ProblemResponse(code = "400", description = "La contraseña es incorrecta")
  @ProblemResponse(code = "404", description = "La cuenta autenticada no existe o no está activa")
  @ProblemResponse(code = "409", description = "El 2FA no está activo")
  @ProblemResponse(code = "422", description = "El request contiene datos inválidos")
  public ResponseEntity<RecoveryCodesResponse> regenerateRecoveryCodes(
      @Valid @RequestBody TwoFactorPasswordRequest request, Principal principal) {
    RecoveryCodes codes =
        regenerateRecoveryCodes.execute(
            new TwoFactorPasswordCommand(new Username(principal.getName()), request.password()));
    return ResponseEntity.ok(new RecoveryCodesResponse(codes.codes()));
  }

  @DeleteMapping
  @BearerOperation(
      summary = "Desactivar el segundo factor",
      description =
          "Desactiva el 2FA y borra los códigos de recuperación. Requiere la contraseña; los "
              + "logins siguientes ya no piden el segundo factor.")
  @ApiResponse(responseCode = "204", description = "2FA desactivado", content = @Content)
  @UnauthorizedResponse
  @ProblemResponse(code = "400", description = "La contraseña es incorrecta")
  @ProblemResponse(code = "404", description = "La cuenta autenticada no existe o no está activa")
  @ProblemResponse(code = "409", description = "El 2FA no está activo")
  @ProblemResponse(code = "422", description = "El request contiene datos inválidos")
  public ResponseEntity<Void> disable(
      @Valid @RequestBody TwoFactorPasswordRequest request, Principal principal) {
    disable.execute(
        new TwoFactorPasswordCommand(new Username(principal.getName()), request.password()));
    return ResponseEntity.noContent().build();
  }
}
