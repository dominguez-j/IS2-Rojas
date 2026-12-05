package com.discordia.voice.configuration;

import java.net.http.HttpClient;
import java.time.Duration;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.web.client.RestClient;

@Configuration
public class ServerServiceConfiguration {

  // server-service escala a cero en Cloud Run: el arranque en frío tarda varios segundos.
  private static final Duration TIMEOUT = Duration.ofSeconds(15);

  @Bean
  RestClient serverServiceRestClient(@Value("${servers-service.uri}") String baseUrl) {
    var requestFactory =
        new JdkClientHttpRequestFactory(HttpClient.newBuilder().connectTimeout(TIMEOUT).build());
    requestFactory.setReadTimeout(TIMEOUT);
    return RestClient.builder().baseUrl(baseUrl).requestFactory(requestFactory).build();
  }
}
