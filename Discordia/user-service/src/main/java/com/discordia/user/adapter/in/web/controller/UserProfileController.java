package com.discordia.user.adapter.in.web.controller;

import com.discordia.user.adapter.in.web.dto.*;
import com.discordia.user.adapter.in.web.openapi.BearerOperation;
import com.discordia.user.adapter.in.web.openapi.ProblemResponse;
import com.discordia.user.adapter.in.web.openapi.UnauthorizedResponse;
import com.discordia.user.adapter.in.web.service.UserProfileModelService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.security.Principal;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.http.CacheControl;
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
@RequestMapping("/api/v1/users/profiles/")
@RequiredArgsConstructor
@Tag(name = "Profiles", description = "Consulta de perfiles de usuario")
public class UserProfileController {
  private final UserProfileModelService profileService;

  @GetMapping("/{username}/avatar")
  @Operation(
      summary = "Obtener el avatar vigente o su color de fallback",
      description =
          "Devuelve una URL GET firmada por cinco minutos para la generación validada. Sin avatar, la URL es null.",
      security = @SecurityRequirement(name = "bearerAuth"))
  @ApiResponses({
    @ApiResponse(responseCode = "200", description = "Avatar y color de fallback"),
    @ApiResponse(responseCode = "401", description = "Autenticación requerida", content = @Content),
    @ApiResponse(responseCode = "403", description = "Identidad autenticada inválida"),
    @ApiResponse(responseCode = "404", description = "Perfil activo no encontrado"),
    @ApiResponse(responseCode = "422", description = "Username inválido"),
    @ApiResponse(responseCode = "503", description = "Firma de descarga no disponible")
  })
  public ResponseEntity<AvatarResponse> getAvatar(
      @PathVariable String username, Principal principal) {
    return ResponseEntity.ok()
        .cacheControl(CacheControl.noStore())
        .body(profileService.getAvatar(username, principal));
  }

  @GetMapping("/{username}/avatar/thumbnail")
  @Operation(
      summary = "Obtener la miniatura del avatar vigente",
      description =
          "Devuelve una URL GET firmada por cinco minutos como máximo. Si todavía no hay miniatura, "
              + "la URL y las dimensiones son null, y se conserva el color de fallback.",
      security = @SecurityRequirement(name = "bearerAuth"))
  @ApiResponses({
    @ApiResponse(responseCode = "200", description = "Miniatura disponible o color de fallback"),
    @ApiResponse(responseCode = "401", description = "Autenticación requerida", content = @Content),
    @ApiResponse(responseCode = "403", description = "Identidad autenticada inválida"),
    @ApiResponse(responseCode = "404", description = "Perfil activo no encontrado"),
    @ApiResponse(responseCode = "422", description = "Username inválido"),
    @ApiResponse(responseCode = "503", description = "Firma de la miniatura no disponible")
  })
  public ResponseEntity<AvatarThumbnailResponse> getAvatarThumbnail(
      @PathVariable String username, Principal principal) {
    return ResponseEntity.ok()
        .cacheControl(CacheControl.noStore())
        .body(profileService.getAvatarThumbnail(username, principal));
  }

  @DeleteMapping("/{username}/avatar")
  @Operation(
      summary = "Eliminar el avatar propio y cancelar intentos previos",
      description =
          "Quita la referencia y registra limpieza asíncrona. Los resultados tardíos no restauran la imagen.",
      security = @SecurityRequirement(name = "bearerAuth"))
  @ApiResponses({
    @ApiResponse(
        responseCode = "204",
        description = "Avatar eliminado o ya ausente",
        content = @Content),
    @ApiResponse(responseCode = "401", description = "Autenticación requerida", content = @Content),
    @ApiResponse(responseCode = "403", description = "Solo el propietario puede eliminarlo"),
    @ApiResponse(responseCode = "404", description = "Perfil activo no encontrado"),
    @ApiResponse(responseCode = "422", description = "Username inválido")
  })
  public ResponseEntity<Void> deleteAvatar(@PathVariable String username, Principal principal) {
    profileService.deleteAvatar(username, principal);
    return ResponseEntity.noContent().cacheControl(CacheControl.noStore()).build();
  }

  @PatchMapping("/{username}/avatar")
  @Operation(
      summary = "Configurar el color de fallback propio",
      security = @SecurityRequirement(name = "bearerAuth"))
  @ApiResponses({
    @ApiResponse(responseCode = "204", description = "Color actualizado", content = @Content),
    @ApiResponse(responseCode = "401", description = "Autenticación requerida", content = @Content),
    @ApiResponse(responseCode = "403", description = "Solo el propietario puede cambiarlo"),
    @ApiResponse(responseCode = "404", description = "Perfil activo no encontrado"),
    @ApiResponse(responseCode = "422", description = "Color inválido; usar #RRGGBB")
  })
  public ResponseEntity<Void> updateAvatarColor(
      @PathVariable String username,
      @Valid @RequestBody AvatarColorRequest request,
      Principal principal) {
    profileService.updateAvatarColor(username, request, principal);
    return ResponseEntity.noContent().cacheControl(CacheControl.noStore()).build();
  }

  @GetMapping("/{username}/avatar/attempts/{uploadId}")
  @Operation(
      summary = "Consultar el resultado de un intento propio",
      security = @SecurityRequirement(name = "bearerAuth"))
  @ApiResponses({
    @ApiResponse(responseCode = "200", description = "Estado del intento"),
    @ApiResponse(responseCode = "401", description = "Autenticación requerida", content = @Content),
    @ApiResponse(
        responseCode = "403",
        description = "Solo el propietario puede consultar intentos",
        content =
            @Content(
                mediaType = "application/json",
                schema = @Schema(implementation = ProblemDetail.class))),
    @ApiResponse(
        responseCode = "404",
        description = "Intento del usuario no encontrado",
        content =
            @Content(
                mediaType = "application/json",
                schema = @Schema(implementation = ProblemDetail.class))),
    @ApiResponse(
        responseCode = "422",
        description = "Username o identificador de intento inválido",
        content =
            @Content(
                mediaType = "application/json",
                schema = @Schema(implementation = ProblemDetail.class)))
  })
  public ResponseEntity<AvatarAttemptResponse> getAvatarAttempt(
      @PathVariable String username, @PathVariable UUID uploadId, Principal principal) {
    return ResponseEntity.ok()
        .cacheControl(CacheControl.noStore())
        .body(profileService.getAvatarAttempt(username, uploadId, principal));
  }

  @PostMapping("/{username}/avatar")
  @Operation(
      summary = "Autorizar la carga del avatar propio",
      description =
          "Devuelve una URL PUT firmada por cinco minutos, para cargar hasta 5 MB al bucket pendiente. No valida ni actualiza el avatar del perfil.",
      security = @SecurityRequirement(name = "bearerAuth"))
  @ApiResponses({
    @ApiResponse(responseCode = "200", description = "URL y headers de carga generados"),
    @ApiResponse(
        responseCode = "401",
        description = "Token ausente o inválido",
        content = @Content),
    @ApiResponse(responseCode = "403", description = "Solo el propietario puede cargar el avatar"),
    @ApiResponse(responseCode = "404", description = "Perfil activo no encontrado"),
    @ApiResponse(responseCode = "422", description = "Username o tipo MIME inválido"),
    @ApiResponse(responseCode = "503", description = "Firma temporalmente no disponible")
  })
  public ResponseEntity<AvatarUploadResponse> createAvatarUpload(
      @PathVariable String username,
      @Valid @RequestBody AvatarUploadRequest request,
      Principal principal) {
    return ResponseEntity.ok()
        .cacheControl(org.springframework.http.CacheControl.noStore())
        .body(profileService.createAvatarUpload(username, request, principal));
  }

  @GetMapping("/{username}")
  @BearerOperation(
      summary = "Obtener un perfil por username",
      description =
          "Busca por username normalizado en minúsculas, no por alias. El email solamente se "
              + "incluye cuando el usuario autenticado es propietario del perfil.")
  @ApiResponse(
      responseCode = "200",
      description = "Perfil encontrado",
      content =
          @Content(
              mediaType = "application/json",
              schema = @Schema(implementation = UserProfileResponse.class)))
  @UnauthorizedResponse
  @ProblemResponse(code = "403", description = "La identidad autenticada no es válida")
  @ProblemResponse(code = "404", description = "No existe un perfil activo para el username")
  @ProblemResponse(code = "422", description = "El username tiene un formato inválido")
  public ResponseEntity<UserProfileResponse> getByUsername(
      @Parameter(
              description =
                  "Username único después de remover espacios exteriores y convertirlo a "
                      + "minúsculas",
              example = "testuser")
          @PathVariable
          String username,
      Principal principal) {
    return ResponseEntity.ok(profileService.getByUsername(username, principal));
  }

  @PatchMapping("/{username}")
  @BearerOperation(
      summary = "Actualizar el perfil propio",
      description =
          "Actualiza parcialmente alias, descripción, estado y avatarCrop. El recorte exige el uploadId del avatar vigente. El identificador y el username "
              + "son inmutables. La metadata actualiza updatedAt automáticamente.")
  @ApiResponse(
      responseCode = "200",
      description = "Perfil actualizado",
      content =
          @Content(
              mediaType = "application/json",
              schema = @Schema(implementation = UserProfileResponse.class)))
  @UnauthorizedResponse
  @ProblemResponse(code = "403", description = "Solo el propietario puede actualizar el perfil")
  @ProblemResponse(code = "404", description = "Perfil no encontrado")
  @ProblemResponse(code = "409", description = "La imagen elegida ya no es el avatar vigente")
  @ProblemResponse(code = "422", description = "No se enviaron cambios o algún campo es inválido")
  public ResponseEntity<UserProfileResponse> update(
      @PathVariable String username,
      @Valid @RequestBody UpdateUserProfileRequest request,
      Principal principal) {
    return ResponseEntity.ok(profileService.update(username, request, principal));
  }
}
