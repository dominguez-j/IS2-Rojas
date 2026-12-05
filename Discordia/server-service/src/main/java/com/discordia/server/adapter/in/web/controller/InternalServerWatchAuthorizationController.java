package com.discordia.server.adapter.in.web.controller;

import com.discordia.server.adapter.in.web.openapi.InternalServiceOperation;
import com.discordia.server.adapter.in.web.openapi.ProblemResponse;
import com.discordia.server.application.usecase.authorization.ServerPermissionVerifier;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequiredArgsConstructor
public class InternalServerWatchAuthorizationController {
  private final ServerPermissionVerifier permissions;

  @GetMapping("/internal/servers/{serverId}/watch-authorization")
  @InternalServiceOperation(
      summary = "Autorizar la observacion de avisos de un servidor",
      description =
          "Consulta interna para Messaging. Requiere ser propietario o miembro del servidor.")
  @ApiResponse(responseCode = "204", description = "Puede observar el servidor", content = @Content)
  @ApiResponse(
      responseCode = "400",
      description = "Falta el parametro username",
      content = @Content)
  @ApiResponse(
      responseCode = "401",
      description = "Credencial interna invalida",
      content = @Content)
  @ProblemResponse(code = "403", description = "El usuario no pertenece al servidor")
  @ProblemResponse(code = "404", description = "El servidor no existe o fue eliminado")
  @ProblemResponse(
      code = "422",
      description = "El servidor o el username tienen un formato invalido")
  public ResponseEntity<Void> authorize(
      @PathVariable UUID serverId, @RequestParam String username) {
    permissions.requireMembership(serverId, username);
    return ResponseEntity.noContent().build();
  }
}
