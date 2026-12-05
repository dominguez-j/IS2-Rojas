package com.discordia.gateway.auth.device;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.sql.DriverManager;
import java.sql.SQLException;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.boot.convert.ApplicationConversionService;
import org.springframework.boot.test.util.TestPropertyValues;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import reactor.core.publisher.Mono;
import reactor.core.scheduler.Schedulers;

@EnabledIfEnvironmentVariable(named = "GW_TEST_POSTGRES_JDBC_URL", matches = ".+")
class DeviceAccountsPostgresTest {

  private static final Duration TIMEOUT = Duration.ofSeconds(10);
  private static final String SCHEMA =
      "gw_device_test_" + UUID.randomUUID().toString().replace("-", "");
  private static final String JDBC = System.getenv("GW_TEST_POSTGRES_JDBC_URL");
  private static final String R2DBC = System.getenv("GW_TEST_POSTGRES_R2DBC_URL");
  private static final String USERNAME = System.getenv("GW_TEST_POSTGRES_USERNAME");
  private static final String PASSWORD =
      System.getenv().getOrDefault("GW_TEST_POSTGRES_PASSWORD", "");

  private static AnnotationConfigApplicationContext context;

  @BeforeAll
  static void migrate() throws SQLException {
    execute("CREATE SCHEMA " + SCHEMA);
    context = openContext();
  }

  @AfterAll
  static void cleanup() throws SQLException {
    if (context != null) {
      context.close();
    }
    execute("DROP SCHEMA IF EXISTS " + SCHEMA + " CASCADE");
  }

  @Test
  void migrationCanRunAgainAndPreservesBindingsAcrossApplicationRestart() {
    var issued = credentials().issue().block(TIMEOUT);
    var sid = UUID.randomUUID();
    assertThat(accounts().saveBinding(issued.installation().id(), "ana", sid, true).block(TIMEOUT))
        .isEqualTo(DeviceAccountsRepository.SaveResult.SAVED);

    try (var restarted = openContext()) {
      var installation =
          restarted
              .getBean(DeviceCredentialService.class)
              .resolve(issued.credential())
              .block(TIMEOUT);
      assertThat(installation.id()).isEqualTo(issued.installation().id());
      assertThat(
              restarted
                  .getBean(DeviceAccountsRepository.class)
                  .list(installation.id())
                  .collectList()
                  .block(TIMEOUT))
          .containsExactly(
              new DeviceAccountsRepository.Binding(
                  "ana", sid, DeviceAccountsRepository.State.LINKED));
    }
  }

  @Test
  void upgradesV1WithExistingLinksAndCanRetireThemAfterV2() throws SQLException {
    String schema = SCHEMA + "_v1";
    execute("CREATE SCHEMA " + schema);
    try {
      Flyway.configure()
          .dataSource(withOption(JDBC, "currentSchema", schema), USERNAME, PASSWORD)
          .target("1")
          .load()
          .migrate();
      UUID installation = UUID.randomUUID();
      UUID sid = UUID.randomUUID();
      execute(
          """
          INSERT INTO %s.device_installations (id, credential_hash, created_at, last_used_at, expires_at)
          VALUES ('%s', decode(repeat('aa', 32), 'hex'), NOW(), NOW(), NOW() + INTERVAL '1 day');
          INSERT INTO %s.device_account_links (installation_id, username, sid, state, created_at, updated_at)
          VALUES ('%s', 'migrate', '%s', 'linked', NOW(), NOW());
          """
              .formatted(schema, installation, schema, installation, sid));

      try (var upgraded = openContext(schema)) {
        var repository = upgraded.getBean(DeviceAccountsRepository.class);
        assertThat(repository.list(installation).collectList().block(TIMEOUT))
            .containsExactly(
                new DeviceAccountsRepository.Binding(
                    "migrate", sid, DeviceAccountsRepository.State.LINKED));
        var removing = repository.beginRemoval(installation, "migrate").block(TIMEOUT);
        var event = repository.completeRemoval(removing, Duration.ZERO).block(TIMEOUT);
        assertThat(event.sid()).isEqualTo(sid);
        assertThat(repository.list(installation).collectList().block(TIMEOUT)).isEmpty();
      }
    } finally {
      execute("DROP SCHEMA " + schema + " CASCADE");
    }
  }

  @Test
  void isolatesInstallationsEvenWhenTheSameAccountIsLinkedToBoth() {
    UUID first = newInstallation();
    UUID second = newInstallation();
    UUID firstSid = UUID.randomUUID();
    UUID secondSid = UUID.randomUUID();
    assertThat(accounts().saveBinding(first, "ana", firstSid, true).block(TIMEOUT))
        .isEqualTo(DeviceAccountsRepository.SaveResult.SAVED);
    assertThat(accounts().saveBinding(second, "ana", secondSid, false).block(TIMEOUT))
        .isEqualTo(DeviceAccountsRepository.SaveResult.ACCOUNT_NOT_LINKED);
    assertThat(accounts().saveBinding(second, "ana", secondSid, true).block(TIMEOUT))
        .isEqualTo(DeviceAccountsRepository.SaveResult.SAVED);
    assertThat(accounts().list(first).collectList().block(TIMEOUT))
        .extracting(DeviceAccountsRepository.Binding::sid)
        .containsExactly(firstSid);
    assertThat(accounts().list(second).collectList().block(TIMEOUT))
        .extracting(DeviceAccountsRepository.Binding::sid)
        .containsExactly(secondSid);
  }

  @Test
  void serializesConcurrentAttemptsAtTheFifthSlot() {
    UUID id = newInstallation();
    fill(id, 4);
    var fifth = accounts().saveBinding(id, "fifth", UUID.randomUUID(), true);
    var sixth = accounts().saveBinding(id, "sixth", UUID.randomUUID(), true);

    assertThat(
            Mono.zip(
                    fifth.subscribeOn(Schedulers.parallel()),
                    sixth.subscribeOn(Schedulers.parallel()))
                .map(result -> List.of(result.getT1(), result.getT2()))
                .block(TIMEOUT))
        .containsExactlyInAnyOrder(
            DeviceAccountsRepository.SaveResult.SAVED,
            DeviceAccountsRepository.SaveResult.ACCOUNT_LIMIT_REACHED);
    assertThat(accounts().list(id).collectList().block(TIMEOUT)).hasSize(5);
  }

  @Test
  void reauthenticationAtCapacityReplacesOneSessionWithoutAddingAnAccount() {
    UUID id = newInstallation();
    fill(id, 5);
    UUID replacement = UUID.randomUUID();

    assertThat(accounts().saveBinding(id, "user0", replacement, false).block(TIMEOUT))
        .isEqualTo(DeviceAccountsRepository.SaveResult.SAVED);
    assertThat(accounts().saveBinding(id, "new-user", UUID.randomUUID(), true).block(TIMEOUT))
        .isEqualTo(DeviceAccountsRepository.SaveResult.ACCOUNT_LIMIT_REACHED);
    var bindings = accounts().list(id).collectList().block(TIMEOUT);
    assertThat(bindings)
        .hasSize(5)
        .contains(
            new DeviceAccountsRepository.Binding(
                "user0", replacement, DeviceAccountsRepository.State.LINKED));
  }

  @Test
  void removingAccountKeepsItsSlotAndRejectsReauthentication() throws SQLException {
    UUID id = newInstallation();
    fill(id, 5);
    execute(
        "UPDATE "
            + SCHEMA
            + ".device_account_links SET state = 'removing' WHERE installation_id = '"
            + id
            + "' AND username = 'user0'");

    assertThat(accounts().saveBinding(id, "user0", UUID.randomUUID(), false).block(TIMEOUT))
        .isEqualTo(DeviceAccountsRepository.SaveResult.ACCOUNT_REMOVING);
    assertThat(accounts().saveBinding(id, "other", UUID.randomUUID(), true).block(TIMEOUT))
        .isEqualTo(DeviceAccountsRepository.SaveResult.ACCOUNT_LIMIT_REACHED);
  }

  @Test
  void expiresCredentialsAndDoesNotRestoreExpiredInstallations() throws SQLException {
    var issued = credentials().issue().block(TIMEOUT);
    UUID id = issued.installation().id();
    assertThat(issued.credential()).matches("[A-Za-z0-9_-]{43}");
    assertThat(issued.toString()).doesNotContain(issued.credential());
    assertThat(credentials().resolve(id.toString()).block(TIMEOUT)).isNull();
    assertThat(issued.installation().expiresAt()).isAfter(Instant.now().plus(Duration.ofDays(89)));
    assertThat(credentials().resolve(issued.credential()).block(TIMEOUT))
        .isEqualTo(issued.installation());
    assertThat(credentials().extend(id).block(TIMEOUT).expiresAt())
        .isAfter(issued.installation().expiresAt());
    execute(
        "UPDATE "
            + SCHEMA
            + ".device_installations SET created_at = NOW() - INTERVAL '91 days', "
            + "last_used_at = NOW() - INTERVAL '91 days', expires_at = NOW() - INTERVAL '1 day' WHERE id = '"
            + id
            + "'");

    assertThat(credentials().resolve(issued.credential()).block(TIMEOUT)).isNull();
    assertThat(credentials().extend(id).block(TIMEOUT)).isNull();
    assertThat(accounts().saveBinding(id, "ana", UUID.randomUUID(), true).block(TIMEOUT))
        .isEqualTo(DeviceAccountsRepository.SaveResult.INSTALLATION_UNAVAILABLE);
  }

  @Test
  void aFailedWriteRollsBackAndLeavesTheRepositoryUsable() {
    UUID id = newInstallation();
    assertThatThrownBy(
            () -> accounts().saveBinding(id, "BAD", UUID.randomUUID(), true).block(TIMEOUT))
        .isInstanceOf(org.springframework.dao.DataIntegrityViolationException.class);
    assertThat(accounts().list(id).collectList().block(TIMEOUT)).isEmpty();
    assertThat(accounts().saveBinding(id, "valid", UUID.randomUUID(), true).block(TIMEOUT))
        .isEqualTo(DeviceAccountsRepository.SaveResult.SAVED);
  }

  private static void fill(UUID id, int count) {
    for (int i = 0; i < count; i++) {
      assertThat(accounts().saveBinding(id, "user" + i, UUID.randomUUID(), true).block(TIMEOUT))
          .isEqualTo(DeviceAccountsRepository.SaveResult.SAVED);
    }
  }

  private static UUID newInstallation() {
    return credentials().issue().block(TIMEOUT).installation().id();
  }

  private static DeviceCredentialService credentials() {
    return context.getBean(DeviceCredentialService.class);
  }

  private static DeviceAccountsRepository accounts() {
    return context.getBean(DeviceAccountsRepository.class);
  }

  private static AnnotationConfigApplicationContext openContext() {
    return openContext(SCHEMA);
  }

  private static AnnotationConfigApplicationContext openContext(String schema) {
    var candidate = new AnnotationConfigApplicationContext();
    candidate
        .getBeanFactory()
        .setConversionService(ApplicationConversionService.getSharedInstance());
    TestPropertyValues.of(
            "ACCOUNT_SWITCHER_ENABLED=true",
            "DEVICE_ACCOUNTS_JDBC_URL=" + withOption(JDBC, "currentSchema", schema),
            "DEVICE_ACCOUNTS_R2DBC_URL=" + withOption(R2DBC, "schema", schema),
            "DEVICE_ACCOUNTS_DB_USERNAME=" + USERNAME,
            "DEVICE_ACCOUNTS_DB_PASSWORD=" + PASSWORD)
        .applyTo(candidate);
    candidate.register(DeviceAccountsConfiguration.class);
    candidate.refresh();
    return candidate;
  }

  private static String withOption(String url, String name, String schema) {
    return url + (url.contains("?") ? "&" : "?") + name + "=" + schema;
  }

  private static void execute(String sql) throws SQLException {
    try (var connection = DriverManager.getConnection(JDBC, USERNAME, PASSWORD);
        var statement = connection.createStatement()) {
      statement.execute(sql);
    }
  }
}
