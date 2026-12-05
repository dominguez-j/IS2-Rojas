package com.discordia.bis.configuration.google;

import com.discordia.bis.adapter.factory.pubsub.SubscriberFactoryImpl;
import com.discordia.bis.configuration.vault.VaultConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;

@Configuration(proxyBeanMethods = false)
@ConditionalOnProperty(name = "bis.google.pubsub.enabled", havingValue = "true")
@Import({VaultConfiguration.class, SubscriberFactoryImpl.class})
public class PubSubConfiguration {}
