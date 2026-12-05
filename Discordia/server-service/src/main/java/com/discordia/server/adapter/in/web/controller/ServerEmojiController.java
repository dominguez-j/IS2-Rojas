package com.discordia.server.adapter.in.web.controller;

import com.discordia.server.adapter.in.web.dto.emoji.EmojiUploadResponse;
import com.discordia.server.adapter.in.web.dto.emoji.RequestEmojiUploadRequest;
import com.discordia.server.adapter.in.web.dto.emoji.ServerEmojisResponse;
import com.discordia.server.adapter.in.web.mapper.ServerEmojiResponseMapper;
import com.discordia.server.adapter.in.web.openapi.BearerOperation;
import com.discordia.server.adapter.in.web.openapi.ProblemResponse;
import com.discordia.server.adapter.in.web.openapi.UnauthorizedResponse;
import com.discordia.server.application.service.ServerEmojiApplicationService;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.security.Principal;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/servers")
@RequiredArgsConstructor
@Tag(name = "Emojis", description = "Emojis personalizados de un servidor")
public class ServerEmojiController {

  private final ServerEmojiApplicationService emojiService;
  private final ServerEmojiResponseMapper emojiMapper;

  @GetMapping("/{serverId}/emojis")
  @BearerOperation(
      summary = "Listar los emojis de un servidor",
      description =
          "Devuelve los emojis del servidor con URL de lectura firmada, incluidos los eliminados para"
              + " resolver el contenido histórico, junto con la capacidad usada y total. Requiere"
              + " ser miembro.")
  @ApiResponse(
      responseCode = "200",
      description = "Emojis del servidor",
      content =
          @Content(
              mediaType = "application/json",
              schema = @Schema(implementation = ServerEmojisResponse.class)))
  @UnauthorizedResponse
  @ProblemResponse(code = "403", description = "No es miembro del servidor")
  @ProblemResponse(code = "404", description = "No existe un servidor con ese id")
  public ResponseEntity<ServerEmojisResponse> getEmojis(
      @PathVariable UUID serverId, Principal principal) {
    return ResponseEntity.ok(
        emojiMapper.toResponse(emojiService.getEmojis(serverId, principal.getName())));
  }

  @PostMapping("/{serverId}/emojis")
  @BearerOperation(
      summary = "Pedir la carga de un emoji personalizado",
      description =
          "Reserva un emoji pendiente y devuelve una URL firmada para subir el archivo (PNG, WebP"
              + " o GIF de hasta 5 MiB) con PUT. El servicio de imágenes lo valida y lo deja"
              + " disponible o rechazado. Requiere el permiso manage_emojis o ser propietario.")
  @ApiResponse(
      responseCode = "201",
      description = "Emoji pendiente y su URL de carga",
      content =
          @Content(
              mediaType = "application/json",
              schema = @Schema(implementation = EmojiUploadResponse.class)))
  @UnauthorizedResponse
  @ProblemResponse(code = "403", description = "No tiene el permiso manage_emojis")
  @ProblemResponse(code = "404", description = "No existe un servidor con ese id")
  @ProblemResponse(
      code = "409",
      description = "Nombre repetido (emoji-name-taken) o sin lugares (emoji-capacity-exceeded)")
  @ProblemResponse(code = "413", description = "El archivo supera los 5 MiB")
  @ProblemResponse(
      code = "422",
      description = "Nombre inválido o tipo que no es PNG, WebP ni GIF (emoji-image-format)")
  @ProblemResponse(code = "503", description = "El almacenamiento de imágenes no está disponible")
  public ResponseEntity<EmojiUploadResponse> requestUpload(
      @PathVariable UUID serverId,
      @Valid @RequestBody RequestEmojiUploadRequest request,
      Principal principal) {
    var ticket =
        emojiService.requestUpload(
            serverId,
            request.name(),
            request.contentType(),
            request.sizeBytes(),
            principal.getName());
    return ResponseEntity.status(HttpStatus.CREATED).body(emojiMapper.toResponse(ticket));
  }

  @DeleteMapping("/{serverId}/emojis/{emojiId}")
  @BearerOperation(
      summary = "Eliminar un emoji personalizado",
      description =
          "Da de baja el emoji: deja de estar disponible para contenido nuevo sin alterar el"
              + " histórico. Requiere el permiso manage_emojis o ser propietario.")
  @ApiResponse(responseCode = "204", description = "Emoji eliminado")
  @UnauthorizedResponse
  @ProblemResponse(code = "403", description = "No tiene el permiso manage_emojis")
  @ProblemResponse(code = "404", description = "No existe el servidor o el emoji")
  public ResponseEntity<Void> deleteEmoji(
      @PathVariable UUID serverId, @PathVariable UUID emojiId, Principal principal) {
    emojiService.deleteEmoji(serverId, emojiId, principal.getName());
    return ResponseEntity.noContent().build();
  }
}
