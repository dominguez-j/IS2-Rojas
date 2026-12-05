package com.discordia.bis.configuration.messageUpload;

import com.discordia.bis.adapter.out.storage.GcsMessageAttachmentDownloadSigner;
import com.discordia.bis.adapter.out.storage.GcsMessageUploadSigner;
import com.discordia.bis.application.port.out.ConfigVault;
import com.discordia.bis.application.port.out.MessageAttachmentDownloadSigner;
import com.discordia.bis.application.port.out.MessageUploadSigner;
import com.discordia.bis.configuration.exception.InvalidWorkerConfiguration;
import com.google.auth.ServiceAccountSigner;
import com.google.auth.oauth2.GoogleCredentials;
import com.google.auth.oauth2.ImpersonatedCredentials;
import com.google.cloud.storage.Storage;
import java.util.List;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration(proxyBeanMethods = false)
@ConditionalOnProperty(name = "bis.message-upload.enabled", havingValue = "true")
class MessageUploadStorageConfiguration {
  @Bean
  ServiceAccountSigner messageUploadServiceAccountSigner(Storage storage, ConfigVault config) {
    if (!(storage.getOptions().getCredentials() instanceof GoogleCredentials google)
        || !config.messageUploadSigner().endsWith(".iam.gserviceaccount.com")
        || config.messageUploadBucket().isBlank()) throw new InvalidWorkerConfiguration();
    return ImpersonatedCredentials.create(
        google,
        config.messageUploadSigner(),
        List.of(),
        List.of("https://www.googleapis.com/auth/cloud-platform"),
        600);
  }

  @Bean
  MessageUploadSigner messageUploadSigner(
      Storage storage, ServiceAccountSigner messageUploadServiceAccountSigner, ConfigVault config) {
    var signer = messageUploadServiceAccountSigner;
    return new GcsMessageUploadSigner(storage, signer, config.messageUploadBucket());
  }

  @Bean
  @ConditionalOnProperty(name = "bis.message-upload.download.enabled", havingValue = "true")
  MessageAttachmentDownloadSigner messageAttachmentDownloadSigner(
      Storage storage, ServiceAccountSigner messageUploadServiceAccountSigner) {
    return new GcsMessageAttachmentDownloadSigner(storage, messageUploadServiceAccountSigner);
  }
}
