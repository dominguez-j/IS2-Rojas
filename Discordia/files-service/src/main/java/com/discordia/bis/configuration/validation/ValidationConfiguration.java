package com.discordia.bis.configuration.validation;

import com.discordia.bis.adapter.in.messaging.GcsEventDecoder;
import com.discordia.bis.adapter.in.messaging.PubSubValidationReceiver;
import com.discordia.bis.adapter.out.image.StructuralImageInspector;
import com.discordia.bis.adapter.out.storage.GcsImageStorage;
import com.discordia.bis.adapter.service.ImageValidationAdapterServiceImpl;
import com.discordia.bis.configuration.outbox.OutboxConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;

@Configuration(proxyBeanMethods = false)
@Import({
  OutboxConfiguration.class,
  GcsImageStorage.class,
  StructuralImageInspector.class,
  ImageValidationAdapterServiceImpl.class,
  GcsEventDecoder.class,
  PubSubValidationReceiver.class,
  ValidationDispatchConfiguration.class,
  PubSubValidationLifecycle.class
})
@ConditionalOnProperty(name = "bis.validation.enabled", havingValue = "true")
public class ValidationConfiguration {}
