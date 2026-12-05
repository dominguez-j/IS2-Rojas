package com.discordia.user.adapter.in.web.controller;

import com.discordia.user.adapter.in.web.dto.ConfigureDevicePinRequest;
import com.discordia.user.adapter.in.web.dto.DevicePinResponse;
import com.discordia.user.adapter.in.web.openapi.BearerOperation;
import com.discordia.user.adapter.in.web.openapi.ProblemResponse;
import com.discordia.user.adapter.in.web.openapi.UnauthorizedResponse;
import com.discordia.user.application.command.ConfigureDevicePinCommand;
import com.discordia.user.application.port.in.ConfigureDevicePinUseCase;
import com.discordia.user.application.result.DevicePinRegistration;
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
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/users/me/device-pins")
@RequiredArgsConstructor
@Tag(name = "Device PIN", description = "Configuración del acceso por PIN en un dispositivo.")
public class DevicePinController {
  private final ConfigureDevicePinUseCase configureDevicePin;

  @PostMapping
  @BearerOperation(
      summary = "Configurar el PIN del dispositivo",
      description =
          "Asocia un PIN numérico a la cuenta autenticada en el dispositivo indicado. Pide la "
              + "contraseña actual y, si la cuenta tiene 2FA, el código: el login con PIN no vence "
              + "ni pide segundo factor, así que un access token robado no debe alcanzar para "
              + "crearlo. Si el dispositivo ya tenía PIN, lo reemplaza, invalida el secreto "
              + "anterior y levanta el bloqueo por intentos fallidos.")
  @ApiResponse(
      responseCode = "201",
      description = "PIN configurado",
      content =
          @Content(
              mediaType = "application/json",
              schema = @Schema(implementation = DevicePinResponse.class)))
  @UnauthorizedResponse
  @ProblemResponse(
      code = "400",
      description =
          "Contraseña incorrecta (`invalid_password`), falta el código 2FA "
              + "(`two_factor_code_required`) o es incorrecto (`invalid_two_factor_code`)")
  @ProblemResponse(code = "404", description = "La cuenta autenticada no existe o no está activa")
  @ProblemResponse(
      code = "409",
      description = "La cuenta no tiene contraseña (ingresa con Google): `pin_requires_password`")
  @ProblemResponse(
      code = "422",
      description = "El PIN o el identificador del dispositivo son inválidos")
  public ResponseEntity<DevicePinResponse> configure(
      @Valid @RequestBody ConfigureDevicePinRequest request, Principal principal) {
    DevicePinRegistration registration =
        configureDevicePin.execute(
            new ConfigureDevicePinCommand(
                new Username(principal.getName()),
                request.deviceId(),
                request.pin(),
                request.password(),
                request.twoFactorCode()));
    return ResponseEntity.status(HttpStatus.CREATED)
        .body(new DevicePinResponse(registration.deviceId(), registration.deviceSecret()));
  }
}
