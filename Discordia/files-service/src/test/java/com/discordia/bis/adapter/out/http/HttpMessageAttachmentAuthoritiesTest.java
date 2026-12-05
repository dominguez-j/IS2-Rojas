package com.discordia.bis.adapter.out.http;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.discordia.bis.application.exception.AttachmentDownloadRejected;
import com.discordia.bis.application.exception.AttachmentDownloadRejected.Reason;
import com.discordia.bis.application.port.out.ConfigVault;
import com.discordia.bis.application.port.out.SecretVault;
import com.sun.net.httpserver.HttpServer;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;

class HttpMessageAttachmentAuthoritiesTest {
  @Test
  void queriesBothAuthoritiesAndRejectsWrongServerOrUnavailableServices() throws Exception {
    var channel = UUID.randomUUID();
    var server = UUID.randomUUID();
    var upload = UUID.randomUUID();
    var secret = "synthetic-credential-for-local-verification";
    var messagingStatus = new AtomicInteger(204);
    var serverStatus = new AtomicInteger(200);
    var http = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
    http.createContext(
        "/internal/servers/channels/" + channel + "/authorization",
        exchange -> {
          try (exchange) {
            var authenticated =
                ("Internal " + secret)
                        .equals(exchange.getRequestHeaders().getFirst("Authorization"))
                    && "username=mateo".equals(exchange.getRequestURI().getQuery());
            int code = authenticated ? serverStatus.get() : 401;
            var payload =
                """
                {"channelId":"%s","serverId":"%s","type":"TEXT","permissions":["view_channels"]}
                """
                    .formatted(channel, server)
                    .getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().set("Content-Type", "application/json");
            exchange.sendResponseHeaders(code, code == 200 ? payload.length : -1);
            if (code == 200) exchange.getResponseBody().write(payload);
          }
        });
    http.createContext(
        "/internal/message-attachments/" + upload + "/channel-link",
        exchange -> {
          try (exchange) {
            var authenticated =
                ("Internal " + secret)
                        .equals(exchange.getRequestHeaders().getFirst("Authorization"))
                    && ("channelId=" + channel).equals(exchange.getRequestURI().getQuery());
            exchange.sendResponseHeaders(authenticated ? messagingStatus.get() : 401, -1);
          }
        });
    http.start();
    try {
      var config = mock(ConfigVault.class);
      var secrets = mock(SecretVault.class);
      var origin = "http://127.0.0.1:" + http.getAddress().getPort();
      when(config.messageDownloadMessagingOrigin()).thenReturn(origin);
      when(config.messageDownloadServersOrigin()).thenReturn(origin);
      when(secrets.internalServiceSecret()).thenReturn(secret);
      var authorities =
          new HttpMessageAttachmentAuthorities(
              config, new SharedSecretServiceIdentityProvider(secrets));
      assertThat(authorities.canRead("mateo", server, channel)).isTrue();
      assertThat(authorities.canRead("mateo", UUID.randomUUID(), channel)).isFalse();
      assertThat(authorities.linked(upload, channel)).isTrue();
      messagingStatus.set(404);
      assertThat(authorities.linked(upload, channel)).isFalse();
      serverStatus.set(503);
      assertThatThrownBy(() -> authorities.canRead("mateo", server, channel))
          .isInstanceOfSatisfying(
              AttachmentDownloadRejected.class,
              failure -> assertThat(failure.getReason()).isEqualTo(Reason.DOWNLOAD_UNAVAILABLE));
    } finally {
      http.stop(0);
    }
  }

  @Test
  void directAttachmentRequiresAnAuthenticatedCurrentDecisionWithMessageId() throws Exception {
    var conversation = UUID.randomUUID();
    var upload = UUID.randomUUID();
    var message = UUID.randomUUID();
    var secret = "synthetic-credential-for-local-verification";
    var status = new AtomicInteger(200);
    var http = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
    http.createContext(
        "/internal/message-attachments/" + upload + "/dm-authorization",
        exchange -> {
          try (exchange) {
            var authorized =
                ("Internal " + secret)
                        .equals(exchange.getRequestHeaders().getFirst("Authorization"))
                    && ("conversationId=" + conversation + "&username=mateo")
                        .equals(exchange.getRequestURI().getQuery());
            int code = authorized ? status.get() : 401;
            var body = ("{\"message_id\":\"" + message + "\"}").getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().set("Content-Type", "application/json");
            exchange.sendResponseHeaders(code, code == 200 ? body.length : -1);
            if (code == 200) exchange.getResponseBody().write(body);
          }
        });
    http.start();
    try {
      var config = mock(ConfigVault.class);
      var secrets = mock(SecretVault.class);
      var origin = "http://127.0.0.1:" + http.getAddress().getPort();
      when(config.messageDownloadMessagingOrigin()).thenReturn(origin);
      when(config.messageDownloadServersOrigin()).thenReturn(origin);
      when(secrets.internalServiceSecret()).thenReturn(secret);
      var authorities =
          new HttpMessageAttachmentAuthorities(
              config, new SharedSecretServiceIdentityProvider(secrets));
      assertThat(authorities.canReadDirectAttachment("mateo", conversation, upload)).isTrue();
      status.set(404);
      assertThat(authorities.canReadDirectAttachment("mateo", conversation, upload)).isFalse();
      for (int unexpected : new int[] {204, 503}) {
        status.set(unexpected);
        assertThatThrownBy(() -> authorities.canReadDirectAttachment("mateo", conversation, upload))
            .isInstanceOfSatisfying(
                AttachmentDownloadRejected.class,
                failure -> assertThat(failure.getReason()).isEqualTo(Reason.DOWNLOAD_UNAVAILABLE));
      }
    } finally {
      http.stop(0);
    }
  }
}
