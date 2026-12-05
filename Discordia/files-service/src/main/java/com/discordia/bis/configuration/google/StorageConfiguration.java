package com.discordia.bis.configuration.google;

import com.google.cloud.storage.Storage;
import com.google.cloud.storage.StorageOptions;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration(proxyBeanMethods = false)
@ConditionalOnProperty(name = "bis.google.storage.enabled", havingValue = "true")
public class StorageConfiguration {
  @Bean(destroyMethod = "close")
  Storage storage() {
    return StorageOptions.http().build().getService();
  }
}
