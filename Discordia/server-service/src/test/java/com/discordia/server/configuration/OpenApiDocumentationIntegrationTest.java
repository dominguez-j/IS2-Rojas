package com.discordia.server.configuration;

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
  void shouldExposeDocumentedServerOperations() throws Exception {
    mockMvc
        .perform(get("/v3/api-docs/v1"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.info.title").value("Discordia Server Service API"))
        .andExpect(jsonPath("$.components.securitySchemes.bearerAuth.scheme").value("bearer"))
        .andExpect(jsonPath("$.servers[0].url").value("/"))
        .andExpect(jsonPath("$.paths['/api/v1/servers/'].post.summary").value("Crear un servidor"))
        .andExpect(
            jsonPath("$.paths['/api/v1/servers/'].post.description")
                .value(containsString("propietario al usuario autenticado")))
        .andExpect(
            jsonPath("$.paths['/api/v1/servers/{serverId}'].get.summary")
                .value("Obtener un servidor por id"))
        .andExpect(
            jsonPath("$.paths['/api/v1/servers/{serverId}'].delete.summary")
                .value("Eliminar un servidor"))
        .andExpect(
            jsonPath("$.paths['/api/v1/admin/servers/{serverId}'].delete.summary")
                .value("Eliminar un servidor desde el backoffice"))
        .andExpect(
            jsonPath("$.paths['/api/v1/servers/channels'].post.summary").value("Crear un canal"))
        .andExpect(
            jsonPath("$.paths['/api/v1/servers/{serverId}/members'].get.summary")
                .value("Listar miembros de un servidor"))
        .andExpect(
            jsonPath("$.paths['/api/v1/servers/categories'].post.summary")
                .value("Crear una categoría"))
        .andExpect(
            jsonPath("$.paths['/api/v1/servers/{serverId}/categories'].get.summary")
                .value("Listar categorías de un servidor"))
        .andExpect(
            jsonPath("$.paths['/api/v1/servers/{serverId}/channels/grouped'].get.summary")
                .value("Listar canales agrupados por categoría"))
        .andExpect(
            jsonPath("$.paths['/api/v1/servers/invitations/{token}/join'].post.summary")
                .value("Unirse a un servidor con una invitación"))
        .andExpect(jsonPath("$.paths['/api/v1/servers/'].post.security[0].bearerAuth").isArray())
        .andExpect(
            jsonPath("$.paths['/api/v1/servers/{serverId}'].patch.responses['400']").exists())
        .andExpect(
            jsonPath("$.paths['/api/v1/servers/{serverId}'].patch.responses['422']").exists())
        .andExpect(jsonPath("$.paths['/api/v1/servers/'].post.responses['400']").exists())
        .andExpect(
            jsonPath("$.components.schemas.ProblemDetail.description")
                .value(containsString("RFC 9457")))
        .andExpect(
            jsonPath("$.components.schemas.ServerResponse.properties.name.example")
                .value("Comunidad Dev"));
  }
}
