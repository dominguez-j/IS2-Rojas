package com.discordia.user.configuration;

import static org.hamcrest.Matchers.containsInAnyOrder;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.web.servlet.MockMvc;

@SpringBootTest
@AutoConfigureMockMvc
class OpenApiDocumentationIntegrationTest {
  @Autowired private MockMvc mockMvc;

  @Test
  void cropDocumentsNullableGroupsAndOptionalDefaultCoordinates() throws Exception {
    var spec = mockMvc.perform(get("/v3/api-docs/v1")).andExpect(status().isOk());
    for (String schema :
        new String[] {"AvatarCropResponse", "AvatarCropRequest", "AvatarCropUpdateRequest"}) {
      spec.andExpect(
          jsonPath("$.components.schemas." + schema + ".type")
              .value(containsInAnyOrder("object", "null")));
    }
    spec.andExpect(
        jsonPath("$.components.schemas.AvatarCropRequest.required")
            .value(containsInAnyOrder("width", "height")));
    spec.andExpect(
        jsonPath("$.components.schemas.AvatarCropUpdateRequest.required")
            .value(containsInAnyOrder("uploadId", "width", "height")));
    for (String field : new String[] {"centerX", "centerY", "radius"})
      spec.andExpect(
          jsonPath("$.components.schemas.AvatarCropRequest.properties." + field + ".type")
              .value(containsInAnyOrder("integer", "null")));
  }

  @Test
  void avatarContractsDescribeEmptyUnauthorizedResponsesAndNullableFields() throws Exception {
    var spec = mockMvc.perform(get("/v3/api-docs/v1")).andExpect(status().isOk());
    String avatar = "$.paths['/api/v1/users/profiles/{username}/avatar']";
    for (String method : new String[] {"get", "post", "delete", "patch"}) {
      spec.andExpect(jsonPath(avatar + "." + method + ".responses['401'].content").doesNotExist());
    }
    String attempt = "$.paths['/api/v1/users/profiles/{username}/avatar/attempts/{uploadId}'].get";
    spec.andExpect(jsonPath(attempt + ".responses['401'].content").doesNotExist());
    for (String status : new String[] {"403", "404", "422"}) {
      spec.andExpect(
          jsonPath(
                  attempt
                      + ".responses['"
                      + status
                      + "'].content['application/json'].schema['$ref']")
              .value("#/components/schemas/ProblemDetail"));
    }
    for (String field : new String[] {"uploadId", "url", "expiresAt"}) {
      spec.andExpect(
          jsonPath("$.components.schemas.AvatarResponse.properties." + field + ".type")
              .value(containsInAnyOrder("string", "null")));
    }
    spec.andExpect(
        jsonPath("$.components.schemas.AvatarAttemptResponse.properties.reason.type")
            .value(containsInAnyOrder("string", "null")));
  }

  @Test
  void shouldExposeV1WithoutInternalOrHealthOperations() throws Exception {
    mockMvc
        .perform(get("/v3/api-docs/v1"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.servers[0].url").value("/"))
        .andExpect(jsonPath("$.paths['/api/v1/users/'].post").exists())
        .andExpect(jsonPath("$.paths['/api/v1/users/{username}'].get").exists())
        .andExpect(jsonPath("$.paths['/api/v1/users/{username}/profile'].get").exists())
        .andExpect(jsonPath("$.paths['/api/v1/users/profiles/{username}'].get").exists())
        .andExpect(
            jsonPath("$.paths['/api/v1/users/profiles/{username}/avatar'].get.responses['422']")
                .exists())
        .andExpect(
            jsonPath("$.paths['/api/v1/users/profiles/{username}/avatar'].delete.responses['422']")
                .exists())
        .andExpect(
            jsonPath("$.paths['/api/v1/users/profiles/{username}/avatar'].patch.responses['404']")
                .exists())
        .andExpect(
            jsonPath(
                    "$.paths['/api/v1/users/profiles/{username}/avatar/attempts/{uploadId}'].get.responses['422']")
                .exists())
        .andExpect(jsonPath("$.paths['/api/v1/users/password-resets'].post").exists())
        .andExpect(jsonPath("$.paths['/api/v1/users/'].post.responses['400']").exists())
        .andExpect(jsonPath("$.paths['/api/v1/users/{username}'].get.responses['400']").exists())
        .andExpect(jsonPath("$.paths['/api/v1/users/{username}'].patch.responses['422']").exists())
        .andExpect(jsonPath("$.paths['/internal/identity/verify']").doesNotExist())
        .andExpect(jsonPath("$.paths['/internal/identity/federated']").doesNotExist())
        .andExpect(jsonPath("$.paths['/livez']").doesNotExist())
        .andExpect(jsonPath("$.paths['/readyz']").doesNotExist());
  }

  @Test
  void shouldExposeDocumentedUserCreationAndProfileOperations() throws Exception {
    mockMvc
        .perform(get("/v3/api-docs"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.info.title").value("Discordia User Service API"))
        .andExpect(jsonPath("$.components.securitySchemes.bearerAuth.scheme").value("bearer"))
        .andExpect(
            jsonPath("$.components.securitySchemes.internalIdentity.name").value("Authorization"))
        .andExpect(jsonPath("$.servers[0].url").value("/"))
        .andExpect(jsonPath("$.paths['/api/v1/users/'].post.summary").value("Crear un usuario"))
        .andExpect(
            jsonPath("$.paths['/api/v1/users/'].post.description")
                .value(containsString("exactamente un perfil inicial")))
        .andExpect(
            jsonPath("$.paths['/api/v1/users/{username}'].get.summary")
                .value("Obtener una cuenta por username"))
        .andExpect(
            jsonPath("$.paths['/api/v1/users/{username}'].delete.summary")
                .value("Eliminar la propia cuenta"))
        .andExpect(
            jsonPath("$.paths['/api/v1/users/profiles/{username}'].get.summary")
                .value("Obtener un perfil por username"))
        .andExpect(
            jsonPath("$.paths['/api/v1/users/profiles/{username}'].get.description")
                .value(containsString("email solamente se incluye")))
        .andExpect(
            jsonPath("$.paths['/api/v1/users/profiles/{username}'].get.security[0].bearerAuth")
                .isArray())
        .andExpect(
            jsonPath("$.paths['/api/v1/users/profiles/{username}'].patch.summary")
                .value("Actualizar el perfil propio"))
        .andExpect(
            jsonPath("$.paths['/internal/identity/verify'].post.tags[0]")
                .value("Internal Identity"))
        .andExpect(
            jsonPath("$.paths['/internal/identity/verify'].post.summary")
                .value("Verificar credenciales locales"))
        .andExpect(
            jsonPath("$.paths['/api/v1/users/password-recovery-requests'].post.summary")
                .value("Solicitar recuperación de contraseña"))
        .andExpect(
            jsonPath("$.paths['/api/v1/users/password-resets'].post.summary")
                .value("Restablecer contraseña"))
        .andExpect(
            jsonPath("$.paths['/api/v1/admin/users'].get.summary")
                .value("Buscar cuentas para backoffice"))
        .andExpect(
            jsonPath("$.paths['/api/v1/admin/users/{username}/suspension'].post.summary")
                .value("Suspender una cuenta"))
        .andExpect(
            jsonPath("$.paths['/api/v1/admin/users/{username}/suspension'].delete.summary")
                .value("Reactivar una cuenta"))
        .andExpect(jsonPath("$.paths['/api/v1/admin/users'].get.security[0].bearerAuth").isArray())
        .andExpect(
            jsonPath("$.components.schemas.ProblemDetail.description")
                .value(containsString("RFC 9457")))
        .andExpect(
            jsonPath("$.components.schemas.UserResponse.properties.username.example")
                .value("testuser"));
  }
}
