package com.discordia.server.configuration;

import com.discordia.server.adapter.out.storage.GcsServerIconImageStorage;
import com.discordia.server.application.port.out.ServerIconImageStoragePort;
import com.google.auth.ServiceAccountSigner;
import com.google.cloud.storage.Storage;
import java.time.Clock;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Los íconos usan los mismos buckets, credenciales y firmante que los emojis: son los buckets que
 * comparte el servicio de imágenes, y cada familia se distingue por el prefijo del objeto.
 */
@Configuration
public class ServerIconStorageConfiguration {

  @Bean
  ServerIconImageStoragePort serverIconImageStorage(
      @Qualifier("emojiStorage") ObjectProvider<Storage> storage,
      @Qualifier("emojiSigner") ObjectProvider<ServiceAccountSigner> signer,
      EmojiStorageProperties properties,
      Clock clock) {
    return new GcsServerIconImageStorage(storage::getObject, signer::getObject, properties, clock);
  }
}
