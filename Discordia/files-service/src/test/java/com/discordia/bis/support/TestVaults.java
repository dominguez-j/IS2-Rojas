package com.discordia.bis.support;

import static org.mockito.Mockito.*;

import com.discordia.bis.application.port.out.ConfigVault;
import java.time.Duration;

/** Configuración sintética de tests; no resuelve ni lee variables del proceso. */
public final class TestVaults {
  private TestVaults() {}

  public static ConfigVault config(String pending, String validated) {
    var config = mock(ConfigVault.class);
    when(config.validationMaxDimension()).thenReturn(8192);
    when(config.validationMaxPixels()).thenReturn(10_000_000L);
    when(config.pendingBucket()).thenReturn(pending);
    when(config.validatedBucket()).thenReturn(validated);
    when(config.outboxLease()).thenReturn(Duration.ofMinutes(2));
    when(config.deletionLease()).thenReturn(Duration.ofMinutes(2));
    when(config.pubSubSubscription()).thenReturn("projects/test/subscriptions/bis");
    when(config.pubSubConcurrency()).thenReturn(8);
    when(config.pubSubMaxOutstandingBytes()).thenReturn(40_000_000L);
    when(config.pubSubMaxAckExtension()).thenReturn(Duration.ofMinutes(30));
    return config;
  }
}
