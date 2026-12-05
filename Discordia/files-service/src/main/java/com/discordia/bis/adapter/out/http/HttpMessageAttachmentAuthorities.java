package com.discordia.bis.adapter.out.http;

import com.discordia.bis.application.exception.AttachmentDownloadRejected;
import com.discordia.bis.application.exception.AttachmentDownloadRejected.Reason;
import com.discordia.bis.application.port.out.ConfigVault;
import com.discordia.bis.application.port.out.MessageAttachmentAuthorities;
import com.discordia.bis.application.port.out.ServiceIdentityProvider;
import com.discordia.bis.configuration.exception.InvalidWorkerConfiguration;
import com.fasterxml.jackson.annotation.JsonProperty;
import java.net.URI;
import java.net.http.HttpClient;
import java.time.Duration;
import java.util.Set;
import java.util.UUID;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.HttpStatus;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;

@Component
@ConditionalOnProperty(name = "bis.message-upload.download.enabled", havingValue = "true")
public final class HttpMessageAttachmentAuthorities implements MessageAttachmentAuthorities {
  private final RestClient messaging;
  private final RestClient servers;

  public HttpMessageAttachmentAuthorities(ConfigVault config, ServiceIdentityProvider identity) {
    var factory =
        new JdkClientHttpRequestFactory(
            HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(2)).build());
    factory.setReadTimeout(Duration.ofSeconds(3));
    var client =
        RestClient.builder()
            .requestFactory(factory)
            .requestInterceptor(
                (request, body, execution) -> {
                  request.getHeaders().set("Authorization", identity.authorizationHeader());
                  return execution.execute(request, body);
                });
    messaging = client.clone().baseUrl(origin(config.messageDownloadMessagingOrigin())).build();
    servers = client.baseUrl(origin(config.messageDownloadServersOrigin())).build();
  }

  @Override
  public boolean linked(UUID uploadId, UUID channelId) {
    try {
      var reply =
          messaging
              .get()
              .uri(
                  "/internal/message-attachments/{uploadId}/channel-link?channelId={channelId}",
                  uploadId,
                  channelId)
              .retrieve()
              .toBodilessEntity();
      if (reply.getStatusCode() == HttpStatus.NO_CONTENT) return true;
      throw new AttachmentDownloadRejected(Reason.DOWNLOAD_UNAVAILABLE);
    } catch (RestClientResponseException failure) {
      if (failure.getStatusCode() == HttpStatus.NOT_FOUND) return false;
      throw new AttachmentDownloadRejected(Reason.DOWNLOAD_UNAVAILABLE);
    } catch (RestClientException failure) {
      throw new AttachmentDownloadRejected(Reason.DOWNLOAD_UNAVAILABLE);
    }
  }

  @Override
  public boolean canRead(String actorId, UUID serverId, UUID channelId) {
    try {
      var response =
          servers
              .get()
              .uri(
                  "/internal/servers/channels/{channelId}/authorization?username={username}",
                  channelId,
                  actorId)
              .retrieve()
              .body(ChannelAuthorization.class);
      if (response == null
          || response.channelId() == null
          || response.serverId() == null
          || response.type() == null
          || response.permissions() == null) {
        throw new AttachmentDownloadRejected(Reason.DOWNLOAD_UNAVAILABLE);
      }
      return channelId.equals(response.channelId())
          && serverId.equals(response.serverId())
          && "TEXT".equals(response.type())
          && response.permissions().contains("view_channels");
    } catch (RestClientResponseException failure) {
      if (failure.getStatusCode() == HttpStatus.NOT_FOUND) return false;
      throw new AttachmentDownloadRejected(Reason.DOWNLOAD_UNAVAILABLE);
    } catch (RestClientException failure) {
      throw new AttachmentDownloadRejected(Reason.DOWNLOAD_UNAVAILABLE);
    }
  }

  @Override
  public boolean canReadDirectAttachment(String actorId, UUID conversationId, UUID uploadId) {
    try {
      var reply =
          messaging
              .get()
              .uri(
                  "/internal/message-attachments/{uploadId}/dm-authorization"
                      + "?conversationId={conversationId}&username={username}",
                  uploadId,
                  conversationId,
                  actorId)
              .retrieve()
              .toEntity(DirectAttachmentAuthorization.class);
      var body = reply.getBody();
      if (reply.getStatusCode() == HttpStatus.OK && body != null && body.messageId() != null) {
        return true;
      }
      throw new AttachmentDownloadRejected(Reason.DOWNLOAD_UNAVAILABLE);
    } catch (RestClientResponseException failure) {
      if (failure.getStatusCode() == HttpStatus.NOT_FOUND) return false;
      throw new AttachmentDownloadRejected(Reason.DOWNLOAD_UNAVAILABLE);
    } catch (RestClientException failure) {
      throw new AttachmentDownloadRejected(Reason.DOWNLOAD_UNAVAILABLE);
    }
  }

  private static String origin(String value) {
    try {
      var uri = URI.create(value);
      boolean local = "localhost".equals(uri.getHost()) || "127.0.0.1".equals(uri.getHost());
      if (uri.getHost() != null
          && uri.getRawUserInfo() == null
          && uri.getRawQuery() == null
          && uri.getRawFragment() == null
          && (uri.getPath().isEmpty() || "/".equals(uri.getPath()))
          && ("https".equals(uri.getScheme()) || (local && "http".equals(uri.getScheme())))) {
        return value;
      }
    } catch (IllegalArgumentException failure) {
      throw new InvalidWorkerConfiguration();
    }
    throw new InvalidWorkerConfiguration();
  }

  private record ChannelAuthorization(
      UUID channelId, UUID serverId, String type, Set<String> permissions) {}

  private record DirectAttachmentAuthorization(@JsonProperty("message_id") UUID messageId) {}
}
