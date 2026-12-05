package com.discordia.bis.adapter.out.persistence;

import static org.assertj.core.api.Assertions.assertThat;

import com.discordia.bis.application.model.AvatarUploadReservation;
import com.discordia.bis.application.port.out.AvatarUploadReservationRepository;
import com.discordia.bis.application.port.out.TransactionManager;
import com.discordia.bis.domain.model.valueObject.UploadKind;
import java.time.Instant;
import java.util.UUID;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.datasource.DriverManagerDataSource;

class AvatarUploadReservationPersistenceTest {
  private static final PostgresFixture POSTGRES = new PostgresFixture();
  private static final Instant NOW = Instant.parse("2026-10-03T12:00:00Z");
  private static JpaPersistenceFixture persistence;

  @Test
  void insertsIdempotentlyAndKeepsTheOriginalReservation() {
    var repository = persistence.bean(AvatarUploadReservationRepository.class);
    var transactions = persistence.bean(TransactionManager.class);
    var owner = "lucia";
    var key = UUID.randomUUID();
    var first = reservation(owner, key, "image/png");
    var replay = reservation(owner, key, "image/jpeg");

    transactions.mutate(() -> repository.insertIfAbsent(first));
    transactions.mutate(() -> repository.insertIfAbsent(replay));

    assertThat(repository.find(owner, key)).contains(first);
    assertThat(repository.find(owner, UUID.randomUUID())).isEmpty();
  }

  @BeforeAll
  static void start() {
    POSTGRES.start();
    var source =
        new DriverManagerDataSource(
            POSTGRES.getJdbcUrl(), POSTGRES.getUsername(), POSTGRES.getPassword());
    Flyway.configure().dataSource(source).load().migrate();
    persistence = new JpaPersistenceFixture(source, false, false);
  }

  @AfterAll
  static void stop() {
    try {
      if (persistence != null) persistence.close();
    } finally {
      POSTGRES.stop();
    }
  }

  private static AvatarUploadReservation reservation(String owner, UUID key, String contentType) {
    var id = UUID.randomUUID();
    return new AvatarUploadReservation(
        id,
        owner,
        key,
        contentType,
        UploadKind.AVATAR.pendingObject(id),
        NOW.plusSeconds(300),
        NOW);
  }
}
