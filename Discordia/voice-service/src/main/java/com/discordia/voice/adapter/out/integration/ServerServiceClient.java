package com.discordia.voice.adapter.out.integration;

import com.discordia.voice.application.port.out.ServerDirectoryPort;
import com.discordia.voice.domain.exception.NotServerMemberException;
import com.discordia.voice.domain.exception.UpstreamUnavailableException;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import java.util.List;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.HttpHeaders;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

/**
 * Consulta a server-service con el token del propio usuario. server-service ya resuelve quién es
 * miembro de qué servidor, así que el servicio de voz no duplica esa lógica: pide los servidores
 * del usuario y los canales del servidor.
 */
@Component
public class ServerServiceClient implements ServerDirectoryPort {

  private static final String VOICE = "VOICE";

  private final RestClient serverService;

  public ServerServiceClient(
      @Qualifier("serverServiceRestClient") RestClient serverServiceRestClient) {
    this.serverService = serverServiceRestClient;
  }

  @Override
  public List<UUID> voiceChannelIds(UUID serverId, String accessToken) {
    List<ServerSummary> servers =
        get("/api/v1/servers/", accessToken, new ParameterizedTypeReference<>() {});
    if (servers.stream().noneMatch(server -> serverId.equals(server.serverId()))) {
      throw new NotServerMemberException("User is not a member of server " + serverId);
    }

    List<ChannelSummary> channels =
        get(
            "/api/v1/servers/" + serverId + "/channels",
            accessToken,
            new ParameterizedTypeReference<>() {});
    return channels.stream()
        .filter(channel -> VOICE.equals(channel.type()))
        .map(ChannelSummary::channelId)
        .toList();
  }

  private <T> List<T> get(
      String path, String accessToken, ParameterizedTypeReference<List<T>> type) {
    try {
      List<T> body =
          serverService
              .get()
              .uri(path)
              .header(HttpHeaders.AUTHORIZATION, "Bearer " + accessToken)
              .retrieve()
              .body(type);
      return body == null ? List.of() : body;
    } catch (RestClientException error) {
      throw new UpstreamUnavailableException("server-service request failed: " + path, error);
    }
  }

  @JsonIgnoreProperties(ignoreUnknown = true)
  record ServerSummary(UUID serverId) {}

  @JsonIgnoreProperties(ignoreUnknown = true)
  record ChannelSummary(UUID channelId, String type) {}
}
