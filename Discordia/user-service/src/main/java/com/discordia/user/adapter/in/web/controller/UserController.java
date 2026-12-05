package com.discordia.user.adapter.in.web.controller;

import com.discordia.user.adapter.in.web.dto.CreateUserRequest;
import com.discordia.user.adapter.in.web.dto.PublicUserResponse;
import com.discordia.user.adapter.in.web.dto.UpdateUserRequest;
import com.discordia.user.adapter.in.web.dto.UserResponse;
import com.discordia.user.adapter.in.web.mapper.UserResponseMapper;
import com.discordia.user.adapter.in.web.openapi.BearerOperation;
import com.discordia.user.adapter.in.web.openapi.ProblemResponse;
import com.discordia.user.adapter.in.web.openapi.UnauthorizedResponse;
import com.discordia.user.adapter.in.web.service.UserModelService;
import com.discordia.user.application.service.UserApplicationService;
import com.discordia.user.domain.model.User;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.ArraySchema;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.security.Principal;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/users/")
@Tag(name = "Users", description = "Administración de cuentas de usuario")
@RequiredArgsConstructor
public class UserController {
  private final UserApplicationService userService;
  private final UserModelService userModelService;
  private final UserResponseMapper userResponseMapper;

  @PostMapping
  @Operation(
      summary = "Crear un usuario",
      description =
          "Crea una cuenta de usuario y exactamente un perfil inicial asociado dentro de la "
              + "misma transacción local. La relación vigente es uno a uno: una cuenta nueva "
              + "queda asociada a un único perfil.")
  @ApiResponse(
      responseCode = "201",
      description = "Usuario y perfil inicial creados",
      content =
          @Content(
              mediaType = "application/json",
              schema = @Schema(implementation = UserResponse.class)))
  @ProblemResponse(code = "409", description = "El email o username ya está en uso")
  @ProblemResponse(code = "422", description = "El request contiene datos inválidos")
  public ResponseEntity<UserResponse> createUser(@Valid @RequestBody CreateUserRequest request) {
    User user = userService.createUser(request.email(), request.username(), request.password());
    return ResponseEntity.status(HttpStatus.CREATED).body(userResponseMapper.toResponse(user));
  }

  @GetMapping("/{username}")
  @BearerOperation(
      summary = "Obtener una cuenta por username",
      description = "Devuelve la cuenta solicitada únicamente si pertenece al usuario autenticado.")
  @ApiResponse(
      responseCode = "200",
      description = "Cuenta encontrada",
      content =
          @Content(
              mediaType = "application/json",
              schema = @Schema(implementation = UserResponse.class)))
  @UnauthorizedResponse
  @ProblemResponse(code = "403", description = "La cuenta no pertenece al usuario autenticado")
  @ProblemResponse(code = "404", description = "No existe una cuenta con ese username")
  @ProblemResponse(code = "422", description = "El username tiene un formato inválido")
  public ResponseEntity<UserResponse> getUserByUsername(
      @PathVariable String username, Principal principal) {
    return ResponseEntity.ok(userModelService.getByUsername(username, principal));
  }

  @GetMapping("/{username}/profile")
  @BearerOperation(
      summary = "Obtener los datos públicos de una cuenta",
      description = "Devuelve los datos públicos mínimos de la cuenta sin requerir ser su dueño.")
  @ApiResponse(
      responseCode = "200",
      description = "Datos públicos de la cuenta",
      content =
          @Content(
              mediaType = "application/json",
              schema = @Schema(implementation = PublicUserResponse.class)))
  @UnauthorizedResponse
  @ProblemResponse(code = "404", description = "No existe una cuenta con ese username")
  @ProblemResponse(code = "422", description = "El username tiene un formato inválido")
  public ResponseEntity<PublicUserResponse> getPublicUser(@PathVariable String username) {
    User user = userService.getPublicUser(username);
    return ResponseEntity.ok(userResponseMapper.toPublicResponse(user));
  }

  @GetMapping
  @BearerOperation(
      summary = "Obtener los datos públicos de varias cuentas",
      description =
          "Devuelve los datos públicos mínimos de las cuentas indicadas por sus usernames.")
  @ApiResponse(
      responseCode = "200",
      description = "Datos públicos de las cuentas encontradas",
      content =
          @Content(
              mediaType = "application/json",
              array = @ArraySchema(schema = @Schema(implementation = PublicUserResponse.class))))
  @ApiResponse(
      responseCode = "400",
      description = "Falta el parámetro requerido usernames",
      content = @Content)
  @UnauthorizedResponse
  @ProblemResponse(code = "422", description = "Alguno de los usernames tiene un formato inválido")
  public ResponseEntity<List<PublicUserResponse>> getPublicUsersByIds(
      @RequestParam List<String> usernames) {
    List<PublicUserResponse> users =
        userService.getPublicUsers(usernames).stream()
            .map(userResponseMapper::toPublicResponse)
            .toList();
    return ResponseEntity.ok(users);
  }

  @DeleteMapping("/{username}")
  @BearerOperation(
      summary = "Eliminar la propia cuenta",
      description = "Elimina la cuenta indicada únicamente si pertenece al usuario autenticado.")
  @ApiResponse(responseCode = "204", description = "Cuenta eliminada")
  @UnauthorizedResponse
  @ProblemResponse(code = "403", description = "La cuenta no pertenece al usuario autenticado")
  @ProblemResponse(code = "404", description = "No existe una cuenta con ese username")
  @ProblemResponse(code = "422", description = "El username tiene un formato inválido")
  public ResponseEntity<Void> deleteUser(@PathVariable String username, Principal principal) {
    userService.deleteUser(username, principal.getName());
    return ResponseEntity.noContent().build();
  }

  @PatchMapping("/{username}")
  @BearerOperation(
      summary = "Actualizar la propia cuenta",
      description = "Actualiza parcialmente el email de la cuenta autenticada.")
  @ApiResponse(
      responseCode = "200",
      description = "Cuenta actualizada",
      content =
          @Content(
              mediaType = "application/json",
              schema = @Schema(implementation = UserResponse.class)))
  @UnauthorizedResponse
  @ProblemResponse(code = "403", description = "La cuenta no pertenece al usuario autenticado")
  @ProblemResponse(code = "404", description = "No existe una cuenta con ese username")
  @ProblemResponse(code = "409", description = "El email o username ya está en uso")
  @ProblemResponse(code = "422", description = "El request contiene datos inválidos")
  public ResponseEntity<UserResponse> updateUser(
      @PathVariable String username,
      @Valid @RequestBody UpdateUserRequest request,
      Principal principal) {
    User user = userService.updateUser(username, request.email(), principal.getName());
    return ResponseEntity.ok(userResponseMapper.toResponse(user));
  }
}
