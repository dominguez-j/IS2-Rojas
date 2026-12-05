package com.discordia.user.adapter.in.web.controller;

import com.discordia.user.adapter.in.web.dto.BlockedUserResponse;
import com.discordia.user.adapter.in.web.dto.BlockedUsersResponse;
import com.discordia.user.adapter.in.web.openapi.BearerOperation;
import com.discordia.user.adapter.in.web.openapi.ProblemResponse;
import com.discordia.user.adapter.in.web.openapi.UnauthorizedResponse;
import com.discordia.user.application.port.in.BlockUserUseCase;
import com.discordia.user.application.port.in.ListBlockedUsersUseCase;
import com.discordia.user.application.port.in.UnblockUserUseCase;
import com.discordia.user.domain.model.valueObject.Username;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.security.Principal;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/users/me/blocks")
@RequiredArgsConstructor
@Tag(name = "User blocks", description = "Bloqueo y desbloqueo de contactos.")
public class UserBlockController {
  private final BlockUserUseCase blockUser;
  private final UnblockUserUseCase unblockUser;
  private final ListBlockedUsersUseCase listBlockedUsers;

  @GetMapping
  @BearerOperation(
      summary = "Listar los usuarios bloqueados",
      description = "Devuelve las relaciones de bloqueo iniciadas por la cuenta autenticada.")
  @ApiResponse(
      responseCode = "200",
      description = "Usuarios bloqueados por la cuenta autenticada",
      content =
          @Content(
              mediaType = "application/json",
              schema = @Schema(implementation = BlockedUsersResponse.class)))
  @UnauthorizedResponse
  public ResponseEntity<BlockedUsersResponse> list(Principal principal) {
    var items =
        listBlockedUsers.execute(new Username(principal.getName())).stream()
            .map(block -> new BlockedUserResponse(block.blocked().value(), block.createdAt()))
            .toList();
    return ResponseEntity.ok(new BlockedUsersResponse(items));
  }

  @PutMapping("/{username}")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  @BearerOperation(
      summary = "Bloquear a un usuario",
      description =
          "Crea una relación de bloqueo. Es idempotente: repetir la operación no cambia el "
              + "resultado. La política de contacto resultante es bidireccional.")
  @UnauthorizedResponse
  @ProblemResponse(code = "404", description = "El usuario a bloquear no existe o no está activo")
  @ProblemResponse(code = "422", description = "El username es inválido o es el propio usuario")
  public void block(@PathVariable String username, Principal principal) {
    blockUser.execute(new Username(principal.getName()), new Username(username));
  }

  @DeleteMapping("/{username}")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  @BearerOperation(
      summary = "Desbloquear a un usuario",
      description = "Elimina la relación de bloqueo si existe. Es idempotente.")
  @UnauthorizedResponse
  @ProblemResponse(code = "422", description = "El username es inválido")
  public void unblock(@PathVariable String username, Principal principal) {
    unblockUser.execute(new Username(principal.getName()), new Username(username));
  }
}
