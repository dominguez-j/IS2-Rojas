package com.discordia.gateway.auth.device;

import com.discordia.gateway.auth.device.DeviceAccountException.Reason;
import io.r2dbc.spi.ConnectionFactory;
import io.r2dbc.spi.Row;
import java.time.Duration;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Locale;
import java.util.UUID;
import java.util.function.Function;
import org.springframework.r2dbc.connection.R2dbcTransactionManager;
import org.springframework.r2dbc.core.DatabaseClient;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.reactive.TransactionalOperator;
import org.springframework.transaction.support.DefaultTransactionDefinition;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

public class DeviceAccountsRepository {

  public record Installation(UUID id, Instant expiresAt) {}

  public record Binding(String username, UUID sid, State state) {}

  record Removal(UUID installationId, String username, UUID sid) {}

  record Revocation(UUID eventId, UUID sid, Instant occurredAt) {}

  public enum State {
    LINKED,
    REMOVING
  }

  public enum SaveResult {
    SAVED,
    INSTALLATION_UNAVAILABLE,
    ACCOUNT_NOT_LINKED,
    ACCOUNT_LIMIT_REACHED,
    ACCOUNT_REMOVING
  }

  private final DatabaseClient database;
  private final TransactionalOperator transaction;
  private final int accountLimit;

  DeviceAccountsRepository(ConnectionFactory connectionFactory, int accountLimit) {
    if (accountLimit < 1) {
      throw new IllegalArgumentException("DEVICE_ACCOUNT_LIMIT debe ser positivo");
    }
    this.accountLimit = accountLimit;
    database = DatabaseClient.create(connectionFactory);
    var definition = new DefaultTransactionDefinition();
    definition.setIsolationLevel(TransactionDefinition.ISOLATION_READ_COMMITTED);
    transaction =
        TransactionalOperator.create(new R2dbcTransactionManager(connectionFactory), definition);
  }

  Mono<Installation> create(byte[] credentialHash, Duration ttl) {
    return Mono.defer(
        () ->
            database
                .sql(
                    """
        INSERT INTO device_installations (id, credential_hash, created_at, last_used_at, expires_at)
        VALUES (:id, :hash, statement_timestamp(), statement_timestamp(),
                statement_timestamp() + :ttl * INTERVAL '1 second')
        RETURNING id, expires_at
        """)
                .bind("id", UUID.randomUUID())
                .bind("hash", credentialHash)
                .bind("ttl", ttl.toSeconds())
                .map((row, metadata) -> installation(row))
                .one());
  }

  Mono<Installation> resolve(byte[] credentialHash) {
    return database
        .sql(
            """
        SELECT id, expires_at FROM device_installations
        WHERE credential_hash = :hash AND expires_at > statement_timestamp()
        """)
        .bind("hash", credentialHash)
        .map((row, metadata) -> installation(row))
        .one();
  }

  Mono<Installation> extend(UUID installationId, Duration ttl) {
    return database
        .sql(
            """
        UPDATE device_installations
        SET last_used_at = GREATEST(last_used_at, statement_timestamp()),
            expires_at = GREATEST(expires_at, statement_timestamp() + :ttl * INTERVAL '1 second')
        WHERE id = :id AND expires_at > clock_timestamp()
        RETURNING id, expires_at
        """)
        .bind("id", installationId)
        .bind("ttl", ttl.toSeconds())
        .map((row, metadata) -> installation(row))
        .one();
  }

  public int accountLimit() {
    return accountLimit;
  }

  public Flux<Binding> list(UUID installationId) {
    return database
        .sql(
            """
        SELECT link.username, link.sid, link.state
        FROM device_account_links link JOIN device_installations installation
          ON installation.id = link.installation_id
        WHERE link.installation_id = :id AND installation.expires_at > statement_timestamp()
        ORDER BY link.username
        """)
        .bind("id", installationId)
        .map((row, metadata) -> binding(row))
        .all();
  }

  /** The caller has already verified the user's identity and the installation credential. */
  public Mono<SaveResult> saveBinding(
      UUID installationId, String username, UUID sid, boolean allowCreate) {
    return saveBinding(installationId, username, sid, allowCreate, binding -> Mono.empty());
  }

  Mono<SaveResult> saveBinding(
      UUID installationId,
      String username,
      UUID sid,
      boolean allowCreate,
      Function<Binding, Mono<Void>> beforeReplace) {
    return transaction.transactional(
        lockActive(installationId)
            .flatMap(
                id ->
                    findBinding(id, username)
                        .flatMap(
                            binding ->
                                binding.state() == State.REMOVING
                                    ? Mono.just(SaveResult.ACCOUNT_REMOVING)
                                    : beforeReplace
                                        .apply(binding)
                                        .then(Mono.defer(() -> writeBinding(id, username, sid))))
                        .switchIfEmpty(
                            Mono.defer(
                                () ->
                                    allowCreate
                                        ? insertUnderLimit(id, username, sid)
                                        : Mono.just(SaveResult.ACCOUNT_NOT_LINKED))))
            .defaultIfEmpty(SaveResult.INSTALLATION_UNAVAILABLE));
  }

  <T> Mono<T> withLinkedBinding(
      UUID installation, String username, Function<Binding, Mono<T>> operation) {
    return transaction.transactional(
        lockActive(installation)
            .switchIfEmpty(Mono.error(Reason.DEVICE_SESSION_REQUIRED::failure))
            .flatMap(id -> findBinding(id, username))
            .switchIfEmpty(Mono.error(Reason.ACCOUNT_NOT_LINKED::failure))
            .flatMap(
                binding ->
                    binding.state() == State.LINKED
                        ? operation.apply(binding)
                        : Mono.error(Reason.ACCOUNT_REMOVING::failure)));
  }

  public Mono<Boolean> ready() {
    return database
        .sql(
            "SELECT to_regclass('device_installations') IS NOT NULL "
                + "AND to_regclass('device_account_links') IS NOT NULL "
                + "AND to_regclass('device_revocation_outbox') IS NOT NULL")
        .map((row, metadata) -> row.get(0, Boolean.class))
        .one()
        .defaultIfEmpty(false);
  }

  Mono<Removal> beginRemoval(UUID installationId, String username) {
    return transaction.transactional(
        lockActive(installationId)
            .switchIfEmpty(Mono.error(Reason.DEVICE_SESSION_REQUIRED::failure))
            .flatMap(
                id ->
                    database
                        .sql(
                            """
            UPDATE device_account_links
            SET state = 'removing', updated_at = CASE WHEN state = 'linked' THEN statement_timestamp() ELSE updated_at END
            WHERE installation_id = :id AND username = :username
            RETURNING installation_id, username, sid
            """)
                        .bind("id", id)
                        .bind("username", username)
                        .map((row, metadata) -> removal(row))
                        .one()));
  }

  Mono<Revocation> completeRemoval(Removal removal, Duration lease) {
    return transaction.transactional(
        database
            .sql(
                """
        WITH removed AS (
            DELETE FROM device_account_links
            WHERE installation_id = :id AND username = :username AND sid = :sid AND state = 'removing'
            RETURNING installation_id, sid, updated_at
        )
        INSERT INTO device_revocation_outbox (event_id, installation_id, session_id, occurred_at, next_attempt_at)
        SELECT gen_random_uuid(), installation_id, sid, updated_at,
               statement_timestamp() + :lease * INTERVAL '1 second' FROM removed
        RETURNING event_id, session_id, occurred_at
        """)
            .bind("id", removal.installationId())
            .bind("username", removal.username())
            .bind("sid", removal.sid())
            .bind("lease", lease.toSeconds())
            .map((row, metadata) -> revocation(row))
            .one());
  }

  Mono<Void> beginExpiredRemovals(int batchSize) {
    return database
        .sql(
            """
        WITH expired AS (
            SELECT i.id FROM device_installations i
            WHERE i.expires_at <= statement_timestamp()
              AND EXISTS (SELECT 1 FROM device_account_links a WHERE a.installation_id = i.id AND a.state = 'linked')
            ORDER BY i.expires_at, i.id LIMIT :batch FOR UPDATE SKIP LOCKED
        )
        UPDATE device_account_links a SET state = 'removing', updated_at = statement_timestamp()
        FROM expired WHERE a.installation_id = expired.id AND a.state = 'linked'
        """)
        .bind("batch", batchSize)
        .fetch()
        .rowsUpdated()
        .then();
  }

  Flux<Removal> pendingRemovals(int batchSize) {
    return database
        .sql(
            """
        SELECT installation_id, username, sid FROM device_account_links
        WHERE state = 'removing' ORDER BY updated_at, sid LIMIT :batch
        """)
        .bind("batch", batchSize)
        .map((row, metadata) -> removal(row))
        .all();
  }

  Flux<Revocation> claimRevocations(int batchSize, Duration lease, Instant cutoff) {
    return database
        .sql(
            """
        WITH due AS (
            SELECT event_id FROM device_revocation_outbox WHERE next_attempt_at <= :cutoff
            ORDER BY next_attempt_at, event_id LIMIT :batch FOR UPDATE SKIP LOCKED
        )
        UPDATE device_revocation_outbox o SET next_attempt_at =
            GREATEST(statement_timestamp(), :cutoff) + :lease * INTERVAL '1 second'
        FROM due WHERE o.event_id = due.event_id
        RETURNING o.event_id, o.session_id, o.occurred_at
        """)
        .bind("batch", batchSize)
        .bind("lease", lease.toSeconds())
        .bind("cutoff", OffsetDateTime.ofInstant(cutoff, ZoneOffset.UTC))
        .map((row, metadata) -> revocation(row))
        .all();
  }

  private static Revocation revocation(Row row) {
    return new Revocation(
        row.get("event_id", UUID.class),
        row.get("session_id", UUID.class),
        row.get("occurred_at", OffsetDateTime.class).toInstant());
  }

  Mono<Void> acknowledgeRevocation(UUID eventId, UUID sid) {
    return database
        .sql("DELETE FROM device_revocation_outbox WHERE event_id = :id AND session_id = :sid")
        .bind("id", eventId)
        .bind("sid", sid)
        .fetch()
        .rowsUpdated()
        .then();
  }

  Mono<Void> purgeExpired(Duration retention, int batchSize) {
    return database
        .sql(
            """
        WITH expired AS (
            SELECT i.id FROM device_installations i
            WHERE i.expires_at <= statement_timestamp() - :retention * INTERVAL '1 second'
              AND NOT EXISTS (SELECT 1 FROM device_account_links a WHERE a.installation_id = i.id)
              AND NOT EXISTS (SELECT 1 FROM device_revocation_outbox o WHERE o.installation_id = i.id)
            ORDER BY i.expires_at, i.id LIMIT :batch FOR UPDATE SKIP LOCKED
        )
        DELETE FROM device_installations i USING expired WHERE i.id = expired.id
        """)
        .bind("retention", retention.toSeconds())
        .bind("batch", batchSize)
        .fetch()
        .rowsUpdated()
        .then();
  }

  private Mono<UUID> lockActive(UUID installationId) {
    // Every writer of account links takes this parent lock before reading or changing the set.
    return database
        .sql(
            """
        WITH locked AS MATERIALIZED (
            SELECT id, expires_at FROM device_installations WHERE id = :id FOR UPDATE
        )
        SELECT id FROM locked WHERE expires_at > clock_timestamp()
        """)
        .bind("id", installationId)
        .map((row, metadata) -> row.get("id", UUID.class))
        .one();
  }

  private Mono<Binding> findBinding(UUID installationId, String username) {
    return database
        .sql(
            """
        SELECT username, sid, state FROM device_account_links
        WHERE installation_id = :id AND username = :username
        """)
        .bind("id", installationId)
        .bind("username", username)
        .map((row, metadata) -> binding(row))
        .one();
  }

  private Mono<SaveResult> insertUnderLimit(UUID installationId, String username, UUID sid) {
    return database
        .sql("SELECT COUNT(*) FROM device_account_links WHERE installation_id = :id")
        .bind("id", installationId)
        .map((row, metadata) -> row.get(0, Long.class))
        .one()
        .flatMap(
            count ->
                count < accountLimit
                    ? writeBinding(installationId, username, sid)
                    : Mono.just(SaveResult.ACCOUNT_LIMIT_REACHED));
  }

  private Mono<SaveResult> writeBinding(UUID installationId, String username, UUID sid) {
    return database
        .sql(
            """
        INSERT INTO device_account_links (installation_id, username, sid, state, created_at, updated_at)
        VALUES (:id, :username, :sid, 'linked', statement_timestamp(), statement_timestamp())
        ON CONFLICT (installation_id, username) DO UPDATE
            SET sid = EXCLUDED.sid, updated_at = EXCLUDED.updated_at
        """)
        .bind("id", installationId)
        .bind("username", username)
        .bind("sid", sid)
        .fetch()
        .rowsUpdated()
        .thenReturn(SaveResult.SAVED);
  }

  private static Installation installation(Row row) {
    return new Installation(
        row.get("id", UUID.class), row.get("expires_at", OffsetDateTime.class).toInstant());
  }

  private static Binding binding(Row row) {
    return new Binding(
        row.get("username", String.class),
        row.get("sid", UUID.class),
        State.valueOf(row.get("state", String.class).toUpperCase(Locale.ROOT)));
  }

  private static Removal removal(Row row) {
    return new Removal(
        row.get("installation_id", UUID.class),
        row.get("username", String.class),
        row.get("sid", UUID.class));
  }
}
