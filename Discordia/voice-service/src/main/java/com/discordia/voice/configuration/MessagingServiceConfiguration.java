package com.discordia.voice.configuration;

import java.net.http.HttpClient;
import java.time.Duration;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.web.client.RestClient;

@Configuration
public class MessagingServiceConfiguration {

  // messaging-service también escala a cero en Cloud Run: mismo timeout que server-service.
  private static final Duration TIMEOUT = Duration.ofSeconds(15);

  @Bean
  RestClient messagingServiceRestClient(@Value("${messaging-service.uri}") String baseUrl) {
    var requestFactory =
        new JdkClientHttpRequestFactory(HttpClient.newBuilder().connectTimeout(TIMEOUT).build());
    requestFactory.setReadTimeout(TIMEOUT);
    return RestClient.builder().baseUrl(baseUrl).requestFactory(requestFactory).build();
  }
}
