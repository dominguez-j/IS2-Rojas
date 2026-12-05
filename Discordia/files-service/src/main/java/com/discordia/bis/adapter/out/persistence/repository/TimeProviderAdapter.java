package com.discordia.bis.adapter.out.persistence.repository;

import com.discordia.bis.application.port.out.TimeProvider;
import java.time.Instant;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

@RequiredArgsConstructor
@Component
@ConditionalOnProperty(name = "bis.tasks.enabled", havingValue = "true")
public class TimeProviderAdapter implements TimeProvider {
  private final WorkerTaskJpaRepository repository;

  @Override
  public Instant now() {
    return repository.databaseTime().truncatedTo(java.time.temporal.ChronoUnit.MICROS);
  }
}
