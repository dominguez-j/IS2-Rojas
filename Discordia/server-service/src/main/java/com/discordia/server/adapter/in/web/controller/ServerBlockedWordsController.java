package com.discordia.server.adapter.in.web.controller;

import com.discordia.server.adapter.in.web.dto.moderation.ServerBlockedWordsResponse;
import com.discordia.server.adapter.in.web.dto.moderation.UpdateBlockedWordsRequest;
import com.discordia.server.adapter.in.web.openapi.BearerOperation;
import com.discordia.server.adapter.in.web.openapi.ProblemResponse;
import com.discordia.server.adapter.in.web.openapi.UnauthorizedResponse;
import com.discordia.server.application.service.BlockedWordsApplicationService;
import com.discordia.server.domain.model.ServerBlockedWord;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.security.Principal;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/servers")
@RequiredArgsConstructor
@Tag(
    name = "Server Blocked Words",
    description = "Palabras prohibidas del servidor: los mensajes que las contienen se bloquean")
public class ServerBlockedWordsController {

  private final BlockedWordsApplicationService blockedWordsService;

  @GetMapping("/{serverId}/blocked-words")
  @BearerOperation(
      summary = "Listar las palabras prohibidas del servidor",
      description =
          "Devuelve las palabras prohibidas en orden alfabético. Requiere el permiso"
              + " manage_messages o ser propietario del servidor.")
  @ApiResponse(
      responseCode = "200",
      description = "Palabras prohibidas del servidor",
      content =
          @Content(
              mediaType = "application/json",
              schema = @Schema(implementation = ServerBlockedWordsResponse.class)))
  @UnauthorizedResponse
  @ProblemResponse(code = "403", description = "No tiene el permiso manage_messages")
  @ProblemResponse(code = "404", description = "No existe el servidor")
  @ProblemResponse(code = "422", description = "El id tiene un formato inválido")
  public ResponseEntity<ServerBlockedWordsResponse> listBlockedWords(
      @PathVariable UUID serverId, Principal principal) {
    List<String> words =
        blockedWordsService.list(serverId, principal.getName()).stream()
            .map(ServerBlockedWord::word)
            .toList();
    return ResponseEntity.ok(new ServerBlockedWordsResponse(words));
  }

  @PutMapping("/{serverId}/blocked-words")
  @BearerOperation(
      summary = "Reemplazar las palabras prohibidas del servidor",
      description =
          "Reemplaza la lista completa de palabras prohibidas y la aplica a los mensajes enviados a"
              + " partir de ese momento. Requiere el permiso manage_messages o ser propietario del"
              + " servidor.")
  @ApiResponse(
      responseCode = "200",
      description = "Lista actualizada",
      content =
          @Content(
              mediaType = "application/json",
              schema = @Schema(implementation = ServerBlockedWordsResponse.class)))
  @UnauthorizedResponse
  @ProblemResponse(code = "403", description = "No tiene el permiso manage_messages")
  @ProblemResponse(code = "404", description = "No existe el servidor")
  @ProblemResponse(code = "422", description = "Alguna palabra no es válida")
  public ResponseEntity<ServerBlockedWordsResponse> updateBlockedWords(
      @PathVariable UUID serverId,
      @Valid @RequestBody UpdateBlockedWordsRequest request,
      Principal principal) {
    List<String> words =
        blockedWordsService.update(serverId, request.words(), principal.getName()).stream()
            .map(ServerBlockedWord::word)
            .toList();
    return ResponseEntity.ok(new ServerBlockedWordsResponse(words));
  }
}
