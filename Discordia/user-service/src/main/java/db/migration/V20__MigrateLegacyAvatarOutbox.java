package db.migration;

import java.nio.charset.StandardCharsets;
import java.sql.*;
import java.time.Instant;
import java.util.*;
import org.flywaydb.core.api.migration.BaseJavaMigration;
import org.flywaydb.core.api.migration.Context;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Migra obligaciones legacy a solicitudes v3 sin alterar los eventos originales. El formato queda
 * fijado dentro de esta migración para que cambios futuros del runtime no alteren su resultado.
 */
public final class V20__MigrateLegacyAvatarOutbox extends BaseJavaMigration {
  private final JsonMapper json = JsonMapper.builder().build();

  @Override
  public void migrate(Context context) throws Exception {
    Connection connection = context.getConnection();
    Map<UUID, Obligation> obligations = loadObligations(connection);
    try (var query =
            connection.prepareStatement(
                """
        SELECT event_id,event_type,payload FROM outbox_events
        WHERE event_type IN ('AvatarObjectsDeletionRequested.v1','AvatarObjectsDeletionRequested.v2')
        ORDER BY created_at,event_id
        """);
        var rows = query.executeQuery()) {
      while (rows.next()) {
        var body = json.readTree(rows.getString("payload"));
        UUID sourceEvent = rows.getObject("event_id", UUID.class);
        if (!sourceEvent.equals(uuid(body, "event_id"))
            || !rows.getString("event_type").equals(text(body, "event_type"))) throw inconsistent();
        UUID upload = uuid(body, "upload_id");
        validateLegacyScope(body, upload);
        if ("AvatarObjectsDeletionRequested.v2".equals(text(body, "event_type"))
            && (!body.has("deletion_id") || !body.has("request_no"))) throw inconsistent();
        UUID id =
            body.has("deletion_id") ? uuid(body, "deletion_id") : legacyIdentity(body, upload);
        if (body.has("request_no")
            && (!body.get("request_no").isIntegralNumber()
                || !body.get("request_no").canConvertToLong())) throw inconsistent();
        long number = body.has("request_no") ? body.get("request_no").asLong() : 1;
        if (number < 1) throw inconsistent();
        String reason = text(body, "reason");
        if (reason.length() > 200) throw inconsistent();
        Instant notBefore = Instant.parse(text(body, "not_before"));
        Obligation obligation = obligations.get(id);
        if (obligation == null) {
          try (var insert =
              connection.prepareStatement(
                  """
              INSERT INTO avatar_deletions(deletion_id,version,upload_id,objects,reason,not_before,
                request_number,event_id,retry_after)
              VALUES (?,0,?,?,?,?,?,?,?)
              """)) {
            insert.setObject(1, id);
            insert.setObject(2, upload);
            insert.setString(3, body.get("objects").toString());
            insert.setString(4, reason);
            insert.setTimestamp(5, Timestamp.from(notBefore));
            insert.setLong(6, number);
            insert.setObject(7, sourceEvent);
            insert.setTimestamp(8, Timestamp.from(notBefore));
            insert.executeUpdate();
          }
          obligation = new Obligation(id, upload, reason, notBefore, number, false);
          obligations.put(id, obligation);
        }
        if (!obligation.upload.equals(upload)
            || !obligation.reason.equals(reason)
            || !obligation.notBefore.equals(notBefore)) throw inconsistent();
        obligation.maximum = Math.max(obligation.maximum, number);
        obligation.sources.add(sourceEvent);
      }
    }
    for (var obligation : obligations.values()) {
      if (obligation.completed) continue;
      if ("OWNER_INACTIVE".equals(obligation.reason)) {
        try (var withdrawal =
            connection.prepareStatement(
                "UPDATE avatar_deletions SET withdrawn_at=statement_timestamp() WHERE deletion_id=?")) {
          withdrawal.setObject(1, obligation.id);
          withdrawal.executeUpdate();
        }
        continue;
      }
      long number = Math.incrementExact(obligation.maximum);
      UUID event =
          UUID.nameUUIDFromBytes(
              (obligation.id + ":v3:" + number).getBytes(StandardCharsets.UTF_8));
      String payload =
          json.writeValueAsString(
              Map.of(
                  "event_id",
                  event.toString(),
                  "event_type",
                  "AvatarObjectsDeletionRequested.v3",
                  "deletion_id",
                  obligation.id.toString(),
                  "upload_id",
                  obligation.upload.toString(),
                  "request_no",
                  number,
                  "reason",
                  obligation.reason,
                  "not_before",
                  obligation.notBefore.toString()));
      try (var insert =
          connection.prepareStatement(
              """
          INSERT INTO avatar_outbox(event_id,deletion_id,event_type,exchange_name,routing_key,payload,
            created_at,next_attempt_at) VALUES (?,?,'AvatarObjectsDeletionRequested.v3',
            'avatar.commands','avatar.delete.v3',?,statement_timestamp(),statement_timestamp())
          """)) {
        insert.setObject(1, event);
        insert.setObject(2, obligation.id);
        insert.setString(3, payload);
        insert.executeUpdate();
      }
      try (var update =
          connection.prepareStatement(
              """
          UPDATE avatar_deletions SET request_number=?,event_id=?,version=version+1,
            retry_after=GREATEST(not_before,statement_timestamp())+INTERVAL '24 hours'
          WHERE deletion_id=?
          """)) {
        update.setLong(1, number);
        update.setObject(2, event);
        update.setObject(3, obligation.id);
        update.executeUpdate();
      }
      for (var source : obligation.sources) {
        try (var link =
            connection.prepareStatement(
                "INSERT INTO avatar_outbox_legacy_source(event_id,source_event_id) VALUES (?,?)")) {
          link.setObject(1, event);
          link.setObject(2, source);
          link.executeUpdate();
        }
      }
    }
  }

  /**
   * Rechaza referencias legacy ajenas al upload o generaciones inválidas antes de convertirlas en
   * una autorización por familia. No consulta GCS ni descarta mensajes.
   */
  private void validateLegacyScope(JsonNode body, UUID upload) {
    var objects = body.get("objects");
    if (objects == null || !objects.isArray() || objects.isEmpty() || objects.size() > 2)
      throw inconsistent();
    Set<String> identities = new HashSet<>();
    for (var object : objects) {
      String bucket = text(object, "bucket"), name = text(object, "object");
      var generation = object.get("generation");
      if (!(name.equals("pending/" + upload) || name.equals("avatars/" + upload))
          || generation == null
          || !generation.isIntegralNumber()
          || !generation.canConvertToLong()
          || generation.asLong() < 1
          || !identities.add(bucket + "\\n" + name + "\\n" + generation.asLong()))
        throw inconsistent();
    }
  }

  /** Lee obligaciones existentes sin cambiar sus identidades ni fusionarlas por upload. */
  private Map<UUID, Obligation> loadObligations(Connection connection) throws SQLException {
    var result = new LinkedHashMap<UUID, Obligation>();
    try (var query = connection.prepareStatement("SELECT * FROM avatar_deletions");
        var rows = query.executeQuery()) {
      while (rows.next()) {
        UUID id = rows.getObject("deletion_id", UUID.class);
        result.put(
            id,
            new Obligation(
                id,
                rows.getObject("upload_id", UUID.class),
                rows.getString("reason"),
                rows.getTimestamp("not_before").toInstant(),
                rows.getLong("request_number"),
                rows.getTimestamp("completed_at") != null));
      }
    }
    return result;
  }

  /** Reproduce la identidad histórica v1 sin modificar objetos ni depender del modelo actual. */
  private UUID legacyIdentity(JsonNode body, UUID upload) {
    var objects = new ArrayList<JsonNode>();
    if (!body.has("objects") || !body.get("objects").isArray() || body.get("objects").isEmpty())
      throw inconsistent();
    body.get("objects").forEach(objects::add);
    objects.sort(
        Comparator.comparing((JsonNode object) -> text(object, "bucket"))
            .thenComparing(object -> text(object, "object"))
            .thenComparingLong(object -> object.get("generation").asLong()));
    var identity = new StringBuilder("avatar-delete:").append(upload);
    for (var object : objects) {
      String bucket = text(object, "bucket"), name = text(object, "object");
      long generation = object.get("generation").asLong();
      if (generation < 1) throw inconsistent();
      identity
          .append(':')
          .append(bucket.length())
          .append(':')
          .append(bucket)
          .append(':')
          .append(name.length())
          .append(':')
          .append(name)
          .append(':')
          .append(generation);
    }
    return UUID.nameUUIDFromBytes(identity.toString().getBytes(StandardCharsets.UTF_8));
  }

  private static String text(JsonNode node, String field) {
    if (!node.has(field) || !node.get(field).isString() || node.get(field).asString().isBlank())
      throw inconsistent();
    return node.get(field).asString();
  }

  private static UUID uuid(JsonNode node, String field) {
    return UUID.fromString(text(node, field));
  }

  private static IllegalStateException inconsistent() {
    return new IllegalStateException(
        "Inconsistent legacy avatar data; migration aborted without discarding messages");
  }

  private static final class Obligation {
    final UUID id, upload;
    final String reason;
    final Instant notBefore;
    final boolean completed;
    final List<UUID> sources = new ArrayList<>();
    long maximum;

    Obligation(
        UUID id, UUID upload, String reason, Instant notBefore, long maximum, boolean completed) {
      this.id = id;
      this.upload = upload;
      this.reason = reason;
      this.notBefore = notBefore;
      this.maximum = maximum;
      this.completed = completed;
    }
  }
}
