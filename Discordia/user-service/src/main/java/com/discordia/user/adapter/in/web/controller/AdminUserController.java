package com.discordia.user.adapter.in.web.controller;

import com.discordia.user.adapter.in.web.dto.AdminUserPageResponse;
import com.discordia.user.adapter.in.web.dto.AdminUserResponse;
import com.discordia.user.adapter.in.web.mapper.AdminUserResponseMapper;
import com.discordia.user.adapter.in.web.openapi.BearerOperation;
import com.discordia.user.adapter.in.web.openapi.ProblemResponse;
import com.discordia.user.adapter.in.web.openapi.UnauthorizedResponse;
import com.discordia.user.application.service.AdminUserService;
import com.discordia.user.domain.model.AccountStatus;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Size;
import java.security.Principal;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/admin/users")
@RequiredArgsConstructor
@Validated
@Tag(name = "Admin Users", description = "Administración de cuentas para backoffice (rol STAFF)")
public class AdminUserController {
  private final AdminUserService adminUserService;
  private final AdminUserResponseMapper responseMapper;

  @GetMapping
  @BearerOperation(
      summary = "Buscar cuentas para backoffice",
      description =
          "Devuelve una página de cuentas activas filtradas por texto y estado. Requiere rol "
              + "STAFF.")
  @ApiResponse(
      responseCode = "200",
      description = "Página de cuentas encontradas",
      content =
          @Content(
              mediaType = "application/json",
              schema = @Schema(implementation = AdminUserPageResponse.class)))
  @UnauthorizedResponse
  @ApiResponse(
      responseCode = "403",
      description = "La identidad autenticada no tiene rol STAFF",
      content = @Content)
  @ProblemResponse(code = "422", description = "Algún parámetro de búsqueda es inválido")
  public ResponseEntity<AdminUserPageResponse> search(
      @RequestParam(required = false) @Size(max = 320) String query,
      @RequestParam(required = false) AccountStatus status,
      @RequestParam(defaultValue = "0") @Min(0) int page,
      @RequestParam(defaultValue = "20") @Min(1) @Max(100) int size) {
    return ResponseEntity.ok(
        responseMapper.toPageResponse(adminUserService.search(query, status, page, size)));
  }

  @GetMapping("/{username}")
  @BearerOperation(
      summary = "Consultar una cuenta para una investigación",
      description = "Devuelve el estado y la fecha de alta de una cuenta. Requiere rol STAFF.")
  @ApiResponse(
      responseCode = "200",
      description = "Cuenta encontrada",
      content =
          @Content(
              mediaType = "application/json",
              schema = @Schema(implementation = AdminUserResponse.class)))
  @UnauthorizedResponse
  @ApiResponse(
      responseCode = "403",
      description = "La identidad autenticada no tiene rol STAFF",
      content = @Content)
  @ProblemResponse(code = "404", description = "La cuenta no existe")
  @ProblemResponse(code = "422", description = "El username tiene un formato inválido")
  public ResponseEntity<AdminUserResponse> find(@PathVariable String username) {
    return ResponseEntity.ok(responseMapper.toResponse(adminUserService.find(username)));
  }

  @PostMapping("/{username}/suspension")
  @BearerOperation(
      summary = "Suspender una cuenta",
      description =
          "Suspende la cuenta indicada y emite el evento de suspensión. Requiere rol STAFF.")
  @ApiResponse(
      responseCode = "200",
      description = "Cuenta suspendida",
      content =
          @Content(
              mediaType = "application/json",
              schema = @Schema(implementation = AdminUserResponse.class)))
  @UnauthorizedResponse
  @ApiResponse(
      responseCode = "403",
      description = "La identidad autenticada no tiene rol STAFF",
      content = @Content)
  @ProblemResponse(code = "404", description = "No existe una cuenta activa con ese username")
  @ProblemResponse(code = "422", description = "El username tiene un formato inválido")
  public ResponseEntity<AdminUserResponse> suspend(
      @PathVariable String username, Principal principal) {
    return ResponseEntity.ok(
        responseMapper.toResponse(adminUserService.suspend(username, principal.getName())));
  }

  @DeleteMapping("/{username}/suspension")
  @BearerOperation(
      summary = "Reactivar una cuenta",
      description = "Reactiva la cuenta suspendida indicada. Requiere rol STAFF.")
  @ApiResponse(
      responseCode = "200",
      description = "Cuenta reactivada",
      content =
          @Content(
              mediaType = "application/json",
              schema = @Schema(implementation = AdminUserResponse.class)))
  @UnauthorizedResponse
  @ApiResponse(
      responseCode = "403",
      description = "La identidad autenticada no tiene rol STAFF",
      content = @Content)
  @ProblemResponse(code = "404", description = "No existe una cuenta activa con ese username")
  @ProblemResponse(code = "422", description = "El username tiene un formato inválido")
  public ResponseEntity<AdminUserResponse> reactivate(
      @PathVariable String username, Principal principal) {
    return ResponseEntity.ok(
        responseMapper.toResponse(adminUserService.reactivate(username, principal.getName())));
  }
}
