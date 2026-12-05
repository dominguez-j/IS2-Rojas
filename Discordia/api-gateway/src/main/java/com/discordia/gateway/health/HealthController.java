package com.discordia.gateway.health;

import com.discordia.gateway.auth.device.DeviceAccountsRepository;
import java.time.Duration;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;
import reactor.core.publisher.Mono;

@RestController
class HealthController {

  private final ObjectProvider<DeviceAccountsRepository> deviceAccounts;
  private final Duration timeout;

  HealthController(
      ObjectProvider<DeviceAccountsRepository> deviceAccounts,
      @Value("${DEVICE_ACCOUNTS_IO_TIMEOUT:PT2S}") Duration timeout) {
    this.deviceAccounts = deviceAccounts;
    this.timeout = timeout;
  }

  @GetMapping("/livez")
  ResponseEntity<Void> livez() {
    return ResponseEntity.ok().build();
  }

  @GetMapping("/readyz")
  Mono<ResponseEntity<Void>> readyz() {
    var accounts = deviceAccounts.getIfAvailable();
    if (accounts == null) {
      return Mono.just(ResponseEntity.ok().build());
    }
    return accounts
        .ready()
        .timeout(timeout)
        .onErrorReturn(false)
        .map(ready -> ready ? ResponseEntity.ok().build() : ResponseEntity.status(503).build());
  }
}
