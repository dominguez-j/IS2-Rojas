package com.discordia.server.adapter.in.web.controller;

import com.discordia.server.adapter.in.web.dto.icon.RequestServerIconUploadRequest;
import com.discordia.server.adapter.in.web.dto.icon.ServerIconResponse;
import com.discordia.server.adapter.in.web.dto.icon.ServerIconUploadResponse;
import com.discordia.server.adapter.in.web.dto.icon.ServerIconUploadStatusResponse;
import com.discordia.server.adapter.in.web.dto.icon.ServerIconsResponse;
import com.discordia.server.adapter.in.web.dto.icon.UpdateServerIconRequest;
import com.discordia.server.adapter.in.web.mapper.ServerIconResponseMapper;
import com.discordia.server.adapter.in.web.openapi.BearerOperation;
import com.discordia.server.adapter.in.web.openapi.ProblemResponse;
import com.discordia.server.adapter.in.web.openapi.UnauthorizedResponse;
import com.discordia.server.application.command.icon.RequestServerIconUploadCommand;
import com.discordia.server.application.command.icon.UpdateServerIconCropCommand;
import com.discordia.server.application.service.ServerIconApplicationService;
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
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/servers")
@RequiredArgsConstructor
@Tag(name = "Server icons", description = "Ícono de un servidor")
public class ServerIconController {

  private final ServerIconApplicationService iconService;
  private final ServerIconResponseMapper iconMapper;

  @GetMapping("/icons")
  @BearerOperation(
      summary = "Listar los íconos de mis servidores",
      description =
          "Devuelve el ícono vigente de cada servidor del usuario con la miniatura firmada (o el"
              + " original mientras no haya miniatura). Los servidores sin ícono no aparecen.")
  @ApiResponse(
      responseCode = "200",
      description = "Íconos de los servidores del usuario",
      content =
          @Content(
              mediaType = "application/json",
              schema = @Schema(implementation = ServerIconsResponse.class)))
  @UnauthorizedResponse
  @ProblemResponse(code = "503", description = "El almacenamiento de imágenes no está disponible")
  public ResponseEntity<ServerIconsResponse> listServerIcons(Principal principal) {
    return ResponseEntity.ok(
        new ServerIconsResponse(
            iconService.listIcons(principal.getName()).stream()
                .map(iconMapper::toResponse)
                .toList()));
  }

  @GetMapping("/{serverId}/icon")
  @BearerOperation(
      summary = "Obtener el ícono de un servidor",
      description =
          "Devuelve el ícono vigente con el original y la miniatura firmados. Requiere ser"
              + " miembro. Sin ícono responde 204.")
  @ApiResponse(
      responseCode = "200",
      description = "Ícono vigente",
      content =
          @Content(
              mediaType = "application/json",
              schema = @Schema(implementation = ServerIconResponse.class)))
  @ApiResponse(responseCode = "204", description = "El servidor no tiene ícono", content = @Content)
  @UnauthorizedResponse
  @ProblemResponse(code = "403", description = "No es miembro del servidor")
  @ProblemResponse(code = "404", description = "No existe un servidor con ese id")
  @ProblemResponse(code = "503", description = "El almacenamiento de imágenes no está disponible")
  public ResponseEntity<ServerIconResponse> getServerIcon(
      @PathVariable UUID serverId, Principal principal) {
    return iconService
        .getIcon(serverId, principal.getName())
        .map(iconMapper::toResponse)
        .map(ResponseEntity::ok)
        .orElseGet(() -> ResponseEntity.noContent().build());
  }

  @PostMapping("/{serverId}/icon/uploads")
  @BearerOperation(
      summary = "Pedir la carga de un ícono",
      description =
          "Reserva un intento y devuelve una URL firmada para subir el archivo (PNG, JPEG o WebP"
              + " de hasta 5 MB) con PUT. El servicio de imágenes lo valida y, si se aprueba,"
              + " pasa a ser el ícono vigente. Solo el propietario del servidor.")
  @ApiResponse(
      responseCode = "201",
      description = "Intento pendiente y su URL de carga",
      content =
          @Content(
              mediaType = "application/json",
              schema = @Schema(implementation = ServerIconUploadResponse.class)))
  @UnauthorizedResponse
  @ProblemResponse(code = "403", description = "No es el propietario del servidor")
  @ProblemResponse(code = "404", description = "No existe un servidor con ese id")
  @ProblemResponse(code = "413", description = "El archivo supera los 5 MB")
  @ProblemResponse(
      code = "422",
      description =
          "Tipo que no es PNG, JPEG ni WebP (server-icon-image-format) o recorte inválido"
              + " (server-icon-crop)")
  @ProblemResponse(code = "503", description = "El almacenamiento de imágenes no está disponible")
  public ResponseEntity<ServerIconUploadResponse> requestServerIconUpload(
      @PathVariable UUID serverId,
      @Valid @RequestBody RequestServerIconUploadRequest request,
      Principal principal) {
    var ticket =
        iconService.requestUpload(
            new RequestServerIconUploadCommand(
                serverId,
                request.contentType(),
                request.sizeBytes(),
                iconMapper.toCrop(request.crop()),
                principal.getName()));
    return ResponseEntity.status(HttpStatus.CREATED).body(iconMapper.toResponse(ticket));
  }

  @GetMapping("/{serverId}/icon/uploads/{uploadId}")
  @BearerOperation(
      summary = "Consultar un intento de carga de ícono",
      description =
          "Estado de la validación de un intento, para saber cuándo quedó aprobado o rechazado."
              + " Solo el propietario del servidor.")
  @ApiResponse(
      responseCode = "200",
      description = "Estado del intento",
      content =
          @Content(
              mediaType = "application/json",
              schema = @Schema(implementation = ServerIconUploadStatusResponse.class)))
  @UnauthorizedResponse
  @ProblemResponse(code = "403", description = "No es el propietario del servidor")
  @ProblemResponse(code = "404", description = "No existe el servidor o el intento")
  public ResponseEntity<ServerIconUploadStatusResponse> getServerIconUpload(
      @PathVariable UUID serverId, @PathVariable UUID uploadId, Principal principal) {
    return ResponseEntity.ok(
        iconMapper.toStatus(iconService.getUpload(serverId, uploadId, principal.getName())));
  }

  @PatchMapping("/{serverId}/icon")
  @BearerOperation(
      summary = "Cambiar el recorte del ícono",
      description =
          "Reemplaza el recorte del ícono vigente sin volver a subir el archivo. Si el uploadId ya"
              + " no es el vigente responde 404. Solo el propietario del servidor.")
  @ApiResponse(
      responseCode = "200",
      description = "Ícono con el recorte nuevo",
      content =
          @Content(
              mediaType = "application/json",
              schema = @Schema(implementation = ServerIconResponse.class)))
  @UnauthorizedResponse
  @ProblemResponse(code = "403", description = "No es el propietario del servidor")
  @ProblemResponse(
      code = "404",
      description = "No existe el servidor o ese ícono ya no es el vigente")
  @ProblemResponse(code = "422", description = "Recorte inválido (server-icon-crop)")
  @ProblemResponse(code = "503", description = "El almacenamiento de imágenes no está disponible")
  public ResponseEntity<ServerIconResponse> updateServerIconCrop(
      @PathVariable UUID serverId,
      @Valid @RequestBody UpdateServerIconRequest request,
      Principal principal) {
    var view =
        iconService.updateCrop(
            new UpdateServerIconCropCommand(
                serverId,
                request.uploadId(),
                iconMapper.toCrop(request.crop()),
                principal.getName()));
    return ResponseEntity.ok(iconMapper.toResponse(view));
  }

  @DeleteMapping("/{serverId}/icon")
  @BearerOperation(
      summary = "Quitar el ícono",
      description =
          "Quita el ícono vigente y cancela las cargas pendientes, para que una aprobación tardía"
              + " no lo vuelva a poner. Sin ícono no hace nada. Solo el propietario del servidor.")
  @ApiResponse(responseCode = "204", description = "Ícono quitado")
  @UnauthorizedResponse
  @ProblemResponse(code = "403", description = "No es el propietario del servidor")
  @ProblemResponse(code = "404", description = "No existe un servidor con ese id")
  public ResponseEntity<Void> removeServerIcon(@PathVariable UUID serverId, Principal principal) {
    iconService.removeIcon(serverId, principal.getName());
    return ResponseEntity.noContent().build();
  }
}
